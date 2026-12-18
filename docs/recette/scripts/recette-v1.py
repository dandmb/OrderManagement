#!/usr/bin/env python3
"""Recette v1 : non-regression boite noire de l'API de gestion de commandes.

Couvre CTT-8 (remises et frais de port), CTT-9 (creation), CTT-10 (confirmation), CTT-11 (annulation),
CTT-15 (consultation), CTT-16 (liste paginee), CTT-17 (expiration des reservations), CTT-18/19 (verrous),
les deux regles cachees non implementees, et les endpoints Actuator / OpenAPI.

Sources des attendus : docs/decisions.md et docs/stories/*.md (jamais l'implementation).
Bibliotheque standard uniquement. Une ligne PASS / FAIL / SKIP par cas ; code de sortie 1 si au moins un FAIL.

Usage :
    python3 docs/recette/scripts/recette-v1.py [--base-url http://localhost:8081]
        [--db-container NOM] [--no-db] [--job-timeout 150]

Preparation de donnees : les commandes sont creees par l'API (donnees de demonstration : clients 1 STANDARD,
2 PREMIUM, 3 VIP ; produits 1 a 5). Seule ecriture directe en base : reculer created_at et reservation_expires_at
de COMMANDES CREEES PAR CE SCRIPT (simulation du temps). Les lectures de stock et les verrous de ligne
(SELECT ... FOR NO KEY UPDATE) passent par `docker exec <conteneur postgres> psql`. Sans acces a la base
(--no-db), les cas qui en dependent sont ignores (SKIP).
"""
import argparse
import http.client
import json
import math
import re
import subprocess
import sys
import threading
import time
from datetime import datetime, timedelta
from decimal import ROUND_HALF_UP, Decimal
from urllib.parse import urlparse

D = Decimal
RESULTS = []  # (story, name, status, message)
CREATED = []  # ids of every order created by this run, for the final cleanup
CFG = {}


class Skip(Exception):
    pass


# --------------------------------------------------------------------------- HTTP

class Resp:
    def __init__(self, status, headers, text):
        self.status = status
        self.headers = headers
        self.text = text
        self._json = None

    @property
    def json(self):
        if self._json is None:
            self._json = json.loads(self.text, parse_float=D)
        return self._json


def http_call(method, path, body=None, raw=None, content_type="application/json", headers=None):
    conn = http.client.HTTPConnection(CFG["host"], CFG["port"], timeout=90)
    h = dict(headers or {})
    data = None
    if body is not None:
        data = json.dumps(body).encode()
        h["Content-Type"] = "application/json"
    elif raw is not None:
        data = raw.encode()
        h["Content-Type"] = content_type
    try:
        conn.request(method, path, body=data, headers=h)
        r = conn.getresponse()
        text = r.read().decode("utf-8", "replace")
        return Resp(r.status, {k.lower(): v for k, v in r.getheaders()}, text)
    finally:
        conn.close()


def get(path, **kw):
    return http_call("GET", path, **kw)


def post(path, body=None, **kw):
    return http_call("POST", path, body=body, **kw)


def create(customer, zone, lines, track=True):
    body = {"customerId": customer, "shippingZone": zone,
            "lines": [{"productId": p, "quantity": q} for p, q in lines]}
    r = post("/orders", body)
    if track and r.status == 201:
        CREATED.append(r.json["id"])
    return r


def create_ok(customer, zone, lines):
    r = create(customer, zone, lines)
    check(r.status == 201, f"creation attendue 201, obtenu {r.status} : {r.text[:200]}")
    return r


def parallel(callables):
    barrier = threading.Barrier(len(callables))
    out = [None] * len(callables)

    def work(i, f):
        barrier.wait()
        try:
            out[i] = f()
        except Exception as e:  # noqa: BLE001
            out[i] = e

    threads = [threading.Thread(target=work, args=(i, f)) for i, f in enumerate(callables)]
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    return out


# --------------------------------------------------------------------------- database (docker exec psql)

def psql(sql, timeout=60):
    cmd = ["docker", "exec", CFG["container"], "psql", "-U", CFG["db_user"], "-d", CFG["db_name"], "-tAqc", sql]
    p = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
    if p.returncode != 0:
        raise RuntimeError(f"psql: {p.stderr.strip()}")
    return p.stdout.strip()


def need_db():
    if not CFG["db"]:
        raise Skip("acces base indisponible (--no-db)")


def stock(pid):
    need_db()
    return int(psql(f"select stock_quantity from product where id={int(pid)}"))


def age(ids, seconds):
    """Simulate time: move created_at and reservation_expires_at of OUR orders backwards."""
    need_db()
    lst = ",".join(str(int(i)) for i in ids)
    psql(f"update orders set created_at = created_at - interval '{int(seconds)} seconds', "
         f"reservation_expires_at = reservation_expires_at - interval '{int(seconds)} seconds' where id in ({lst})")


def metric(name):
    r = get("/actuator/prometheus")
    m = re.search(rf"^{name}(?:\{{[^}}]*\}})?\s+([0-9.eE+-]+)", r.text, re.M)
    return float(m.group(1)) if m else None


# --------------------------------------------------------------------------- assertions

LEAKS = ["Exception", "com.carbookr", "org.springframework", "jakarta.", "java.lang", "hibernate", "SQL", "\tat "]


def check(cond, msg="assertion fausse"):
    if not cond:
        raise AssertionError(msg)


def eq(actual, expected, what=""):
    if actual != expected:
        raise AssertionError(f"{what} attendu {expected!r}, obtenu {actual!r}")


def problem(r, status, code, **props):
    eq(r.status, status, f"statut HTTP ({r.text[:160]})")
    check(r.headers.get("content-type", "").startswith("application/problem+json"),
          f"Content-Type {r.headers.get('content-type')!r} au lieu de application/problem+json")
    b = r.json
    eq(b.get("status"), status, "champ status")
    check(b.get("title"), "title vide")
    check(b.get("detail"), "detail vide")
    eq(b.get("code"), code, "code")
    for leak in LEAKS:
        check(leak not in r.text, f"fuite technique {leak!r} dans {r.text[:200]}")
    for k, v in props.items():
        eq(b.get(k), v, f"propriete {k}")
    return b


def problem_400(r, field, message_part=None):
    b = problem(r, 400, "VALIDATION_ERROR")
    errs = b.get("errors") or []
    hit = [e for e in errs if field in e.get("field", "")]
    check(hit, f"aucune erreur sur {field!r} dans {errs}")
    if message_part:
        check(any(message_part in e.get("message", "") for e in hit), f"message sans {message_part!r} : {hit}")
    return b


ORDER_KEYS = {"id", "customer", "status", "shippingZone", "lines", "amount", "createdAt", "reservationExpiresAt",
              "cancellationReason"}
AMOUNT_KEYS = ("subtotal", "customerDiscount", "volumeDiscount", "shippingFee", "total")


def check_shape(r):
    """Order body : exact keys (null fields present), 2-decimal amounts / 3-decimal weights in the raw JSON text."""
    b = r.json
    eq(set(b.keys()), ORDER_KEYS, "cles de la commande")
    eq(set(b["amount"].keys()), set(AMOUNT_KEYS), "cles de amount")
    for k in AMOUNT_KEYS:
        check(re.search(rf'"{k}":\d+\.\d{{2}}[,}}]', r.text), f"montant {k} sans 2 decimales dans le texte brut")
        check(b["amount"][k] >= 0, f"{k} negatif")
    check(re.search(r'"unitPrice":\d+\.\d{2}[,}]', r.text), "unitPrice sans 2 decimales")
    check(re.search(r'"unitWeightKg":\d+\.\d{3}[,}]', r.text), "unitWeightKg sans 3 decimales")
    check(re.search(r'"lineAmount":\d+\.\d{2}[,}]', r.text), "lineAmount sans 2 decimales")
    ids = [ln["productId"] for ln in b["lines"]]
    eq(ids, sorted(ids), "lignes triees par productId")
    check(b["createdAt"].endswith("Z"), "createdAt non UTC")


def ts(s):
    return datetime.fromisoformat(s.replace("Z", "+00:00"))


# --------------------------------------------------------------------------- pricing oracle (decisions.md, section 1)

PRODUCTS = {1: (D("4.99"), D("0.050")), 2: (D("24.50"), D("0.800")), 3: (D("49.90"), D("1.200")),
            4: (D("189.90"), D("2.500")), 5: (D("349.00"), D("13.500"))}
CUSTOMERS = {1: ("STANDARD", D("0")), 2: ("PREMIUM", D("0.05")), 3: ("VIP", D("0.10"))}


def r2(x):
    return x.quantize(D("0.01"), rounding=ROUND_HALF_UP)


def oracle(customer, zone, lines):
    rate = CUSTOMERS[customer][1]
    st = r2(sum(q * PRODUCTS[p][0] for p, q in lines))
    rc = r2(st * rate)
    ac = st - rc
    rv = r2(ac * D("0.05")) if ac > 100 else D("0.00")
    w = sum(q * PRODUCTS[p][1] for p, q in lines)
    k = math.ceil(w)
    if zone == "FRANCE":
        port = D(0) if st > 150 or w <= 1 else D(2 * math.ceil(w - 1))
    elif zone == "EUROPE":
        port = D(5 + 3 * k)
    else:
        port = D(15 + 5 * k)
    total = max(D(0), ac - rv + port)
    return {"subtotal": st, "customerDiscount": rc, "volumeDiscount": rv, "shippingFee": r2(port), "total": r2(total)}


def amounts(body):
    return {k: body["amount"][k] for k in AMOUNT_KEYS}


# --------------------------------------------------------------------------- case runner

def case(story, name):
    def deco(fn):
        try:
            fn()
            RESULTS.append((story, name, "PASS", ""))
            print(f"PASS  {story:7} {name}")
        except Skip as s:
            RESULTS.append((story, name, "SKIP", str(s)))
            print(f"SKIP  {story:7} {name} -- {s}")
        except AssertionError as e:
            RESULTS.append((story, name, "FAIL", str(e)))
            print(f"FAIL  {story:7} {name} -- {e}")
        except Exception as e:  # noqa: BLE001
            RESULTS.append((story, name, "FAIL", f"{type(e).__name__}: {e}"))
            print(f"FAIL  {story:7} {name} -- {type(e).__name__}: {e}")
        return fn
    return deco


def cancel_quiet(oid):
    try:
        post(f"/orders/{oid}/cancel")
    except Exception:  # noqa: BLE001
        pass


# --------------------------------------------------------------------------- id strictness (decisions.md, section 2)

BAD_INT = ["abc", "1.5", "1e3", "0x1", "0x10", "%2310", "%201", "1%20", "%20", "%2B", "9223372036854775808",
           "-9223372036854775809"]
NON_POSITIVE = ["0", "-1"]
UNKNOWN_ID = ["9223372036854775807"]


def bad_id_checks(method, template):
    for v in BAD_INT:
        r = http_call(method, template.format(v))
        problem_400(r, "id", "must be an integer")
    for v in NON_POSITIVE:
        r = http_call(method, template.format(v))
        problem_400(r, "id", "must be greater than 0")


# =========================================================================== main

def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--base-url", default="http://localhost:8081")
    ap.add_argument("--db-container", default=None, help="conteneur PostgreSQL (defaut : premier 'postgres' de docker ps)")
    ap.add_argument("--db-user", default="order_management")
    ap.add_argument("--db-name", default="order_management")
    ap.add_argument("--no-db", action="store_true", help="ne pas utiliser la base (cas dependants ignores)")
    ap.add_argument("--job-timeout", type=int, default=150, help="attente max du job d'expiration (s)")
    args = ap.parse_args()

    u = urlparse(args.base_url)
    CFG.update(host=u.hostname, port=u.port or 80, db_user=args.db_user, db_name=args.db_name,
               job_timeout=args.job_timeout, container=args.db_container, db=not args.no_db)

    # ---- preflight
    try:
        h = get("/actuator/health")
        eq(h.status, 200, "health")
    except Exception as e:  # noqa: BLE001
        print(f"ABORT application injoignable sur {args.base_url} : {e}")
        return 2
    if CFG["db"]:
        try:
            if not CFG["container"]:
                names = subprocess.run(["docker", "ps", "--filter", "name=postgres", "--format", "{{.Names}}"],
                                       capture_output=True, text=True, timeout=30).stdout.split()
                CFG["container"] = names[0]
            psql("select 1")
        except Exception as e:  # noqa: BLE001
            print(f"INFO base inaccessible ({e}) : cas dependants ignores")
            CFG["db"] = False
    initial = {p: stock(p) for p in PRODUCTS} if CFG["db"] else {}
    print(f"INFO cible {args.base_url} ; base {'oui' if CFG['db'] else 'non'} ; stocks initiaux {initial}")
    conc0 = metric("orders_concurrent_modifications_total")

    run_pricing()
    run_creation()
    run_consultation()
    run_list()
    run_confirm()
    run_cancel()
    run_locks()
    run_expiry()
    run_actuator()

    conc1 = metric("orders_concurrent_modifications_total")

    @case("CTT-18/19", "Aucun conflit de version (orders_concurrent_modifications_total inchange sur toute la recette)")
    def _():
        eq(conc1 or 0.0, conc0 or 0.0, "compteur de conflits")

    # ---- cleanup : cancel everything still open, then check the stocks
    for oid in CREATED:
        try:
            r = get(f"/orders/{oid}")
            if r.status == 200 and r.json["status"] in ("PENDING", "CONFIRMED"):
                post(f"/orders/{oid}/cancel")
        except Exception:  # noqa: BLE001
            pass

    @case("Nettoyage", "Stocks restaures apres annulation de toutes les commandes du script (fuite attendue : 1 unite du produit 1)")
    def _():
        need_db()
        final = {p: stock(p) for p in PRODUCTS}
        # One CONFIRMED order is aged past 24 h (CTT-11 window test) and cannot be cancelled any more.
        expected = dict(initial)
        expected[1] -= 1
        eq(final, expected, f"stocks (initiaux {initial})")

    # ---- summary
    n = {s: sum(1 for r in RESULTS if r[2] == s) for s in ("PASS", "FAIL", "SKIP")}
    print(f"\nRESUME : {len(RESULTS)} cas, {n['PASS']} PASS, {n['FAIL']} FAIL, {n['SKIP']} SKIP ; "
          f"{len(CREATED)} commandes creees par le script")
    for s, name, st, msg in RESULTS:
        if st == "FAIL":
            print(f"  FAIL {s} {name} -- {msg}")
    return 1 if n["FAIL"] else 0


# =========================================================================== CTT-8 : remises et frais de port (via l'API)

HARD = [
    # (id, customer, zone, lines, expected subtotal, customerDiscount, volumeDiscount, shippingFee, total) : calcule a la main
    ("H1 STANDARD FRANCE 1xP2 (pas de remise, 0,8 kg)", 1, "FRANCE", [(2, 1)], "24.50", "0.00", "0.00", "0.00", "24.50"),
    ("H2 VIP FRANCE 1xP4 (livraison offerte, 5 % sur 170,91)", 3, "FRANCE", [(4, 1)], "189.90", "18.99", "8.55", "0.00", "162.36"),
    ("H3 STANDARD FRANCE 2xP3 (99,80 sans remise volume, port 4)", 1, "FRANCE", [(3, 2)], "99.80", "0.00", "0.00", "4.00", "103.80"),
    ("H4 STANDARD EUROPE 1xP1 (5 + 3 x 1)", 1, "EUROPE", [(1, 1)], "4.99", "0.00", "0.00", "8.00", "12.99"),
    ("H5 STANDARD WORLD 1xP1 (15 + 5 x 1)", 1, "WORLD", [(1, 1)], "4.99", "0.00", "0.00", "20.00", "24.99"),
    ("H6 STANDARD FRANCE 3xP3 (149,70 : port du, 7,485 -> 7,49)", 1, "FRANCE", [(3, 3)], "149.70", "0.00", "7.49", "6.00", "148.21"),
    ("H7 STANDARD FRANCE 3xP3+1xP1 (154,69 : port offert, 7,7345 -> 7,73)", 1, "FRANCE", [(3, 3), (1, 1)], "154.69", "0.00", "7.73", "0.00", "146.96"),
    ("H8 PREMIUM FRANCE 1xP1 (0,2495 -> 0,25)", 2, "FRANCE", [(1, 1)], "4.99", "0.25", "0.00", "0.00", "4.74"),
    ("H9 VIP FRANCE 1xP1 (0,499 -> 0,50)", 3, "FRANCE", [(1, 1)], "4.99", "0.50", "0.00", "0.00", "4.49"),
    ("H10 STANDARD FRANCE 2xP3+1xP1 (104,79 : remise volume 5,24)", 1, "FRANCE", [(3, 2), (1, 1)], "104.79", "0.00", "5.24", "4.00", "103.55"),
    ("H11a STANDARD FRANCE 20xP1 (1,000 kg pile : port 0)", 1, "FRANCE", [(1, 20)], "99.80", "0.00", "0.00", "0.00", "99.80"),
    ("H11b STANDARD FRANCE 21xP1 (1,050 kg : port 2)", 1, "FRANCE", [(1, 21)], "104.79", "0.00", "5.24", "2.00", "101.55"),
    ("H12 VIP EUROPE 1xP4 (port 5 + 3 x 3, non remise)", 3, "EUROPE", [(4, 1)], "189.90", "18.99", "8.55", "14.00", "176.36"),
    ("H15 VIP FRANCE 2xP3+2xP1 (109,78 > 100 mais apres remise client 98,80 : pas de remise volume)", 3, "FRANCE", [(3, 2), (1, 2)], "109.78", "10.98", "0.00", "4.00", "102.80"),
    ("H17 STANDARD WORLD 1xP5 (13,5 kg : 15 + 5 x 14)", 1, "WORLD", [(5, 1)], "349.00", "0.00", "17.45", "85.00", "416.55"),
    ("H18 STANDARD FRANCE 1xP5 (livraison offerte)", 1, "FRANCE", [(5, 1)], "349.00", "0.00", "17.45", "0.00", "331.55"),
    ("H19 STANDARD FRANCE 6xP2 (147,00 : port 2 x 4 = 8)", 1, "FRANCE", [(2, 6)], "147.00", "0.00", "7.35", "8.00", "147.65"),
]

GRID_BASKETS = [[(1, 1)], [(2, 1)], [(3, 2)], [(3, 3)], [(3, 3), (1, 1)], [(4, 1)], [(2, 6)], [(1, 20)], [(1, 21)],
                [(3, 2), (1, 2)]]


def run_pricing():
    for name, cust, zone, lines, st, rc, rv, port, total in HARD:
        @case("CTT-8", f"Montants a la main : {name}")
        def _():
            r = create_ok(cust, zone, lines)
            check_shape(r)
            exp = dict(zip(AMOUNT_KEYS, (D(st), D(rc), D(rv), D(port), D(total))))
            eq(amounts(r.json), exp, "amount")
            eq(amounts(r.json), oracle(cust, zone, lines), "amount vs oracle")
            cancel_quiet(r.json["id"])

    zones = ("FRANCE", "EUROPE", "WORLD")
    for cust in (1, 2, 3):
        for zone in zones:
            for basket in GRID_BASKETS:
                label = f"{CUSTOMERS[cust][0]} {zone} " + "+".join(f"{q}xP{p}" for p, q in basket)

                @case("CTT-8", f"Grille vs formule de decisions.md : {label}")
                def _():
                    r = create_ok(cust, zone, basket)
                    check_shape(r)
                    exp = oracle(cust, zone, basket)
                    eq(amounts(r.json), exp, "amount")
                    b = r.json
                    # invariants: total = subtotal - customerDiscount - volumeDiscount + shippingFee
                    a = b["amount"]
                    eq(a["total"], a["subtotal"] - a["customerDiscount"] - a["volumeDiscount"] + a["shippingFee"],
                       "total = ST - RC - RV + port")
                    cancel_quiet(b["id"])

    @case("CTT-8", "REGLE CACHEE 1 non implementee : pas de remise de 20 % au-dela de 150 EUR (STANDARD 1xP4 = 180,40)")
    def _():
        r = create_ok(1, "FRANCE", [(4, 1)])
        a = r.json["amount"]
        eq(a["subtotal"], D("189.90"), "subtotal")
        eq(a["volumeDiscount"], D("9.50"), "remise volume = 5 % seulement")
        eq(a["customerDiscount"], D("0.00"), "remise client")
        eq(a["total"], D("180.40"), "total (une remise de 20 % donnerait 151,92)")
        cancel_quiet(r.json["id"])

    @case("CTT-8", "REGLE CACHEE 1 non implementee : VIP 3xP4 a 569,70 EUR = 487,09 (10 % puis 5 % seulement)")
    def _():
        r = create_ok(3, "FRANCE", [(4, 3)])
        eq(amounts(r.json), {"subtotal": D("569.70"), "customerDiscount": D("56.97"), "volumeDiscount": D("25.64"),
                             "shippingFee": D("0.00"), "total": D("487.09")}, "amount")
        cancel_quiet(r.json["id"])

    @case("CTT-8", "Les remises ne portent jamais sur le port (VIP EUROPE : port = 14,00 comme STANDARD)")
    def _():
        ra = create_ok(1, "EUROPE", [(4, 1)])
        rb = create_ok(3, "EUROPE", [(4, 1)])
        eq(ra.json["amount"]["shippingFee"], rb.json["amount"]["shippingFee"], "port STANDARD vs VIP")
        eq(rb.json["amount"]["shippingFee"], D("14.00"), "port")
        cancel_quiet(ra.json["id"])
        cancel_quiet(rb.json["id"])


# =========================================================================== CTT-9 : creation

def run_creation():
    @case("CTT-9", "CA1/CA2 creation nominale PREMIUM FRANCE, lignes triees par productId, Location, GET identique, ids distincts")
    def _():
        lines = [(2, 2), (1, 1)]  # sent in descending order
        s1, s2 = stock(1), stock(2)
        r = create_ok(2, "FRANCE", lines)
        check_shape(r)
        b = r.json
        eq(b["status"], "PENDING", "statut")
        eq(b["shippingZone"], "FRANCE", "zone")
        eq(b["customer"], {"id": 2, "status": "PREMIUM"}, "client")
        eq([ln["productId"] for ln in b["lines"]], [1, 2], "ordre des lignes")
        eq(b["lines"][0], {"productId": 1, "quantity": 1, "unitPrice": D("4.99"), "unitWeightKg": D("0.050"),
                           "lineAmount": D("4.99")}, "ligne P1")
        eq(b["lines"][1], {"productId": 2, "quantity": 2, "unitPrice": D("24.50"), "unitWeightKg": D("0.800"),
                           "lineAmount": D("49.00")}, "ligne P2")
        eq(amounts(b), oracle(2, "FRANCE", lines), "amount")
        eq(b["cancellationReason"], None, "cancellationReason")
        check(r.headers["location"].endswith(f"/orders/{b['id']}"), f"Location {r.headers.get('location')}")
        g = get(r.headers["location"].split(CFG["host"] + ":" + str(CFG["port"]))[-1])
        eq(g.status, 200, "GET Location")
        eq(g.text, r.text, "GET identique a la reponse de creation")
        r2_ = create_ok(2, "FRANCE", lines)
        check(r2_.json["id"] != b["id"], "ids identiques")
        eq(stock(1), s1 - 2, "stock P1 decremente")
        eq(stock(2), s2 - 4, "stock P2 decremente")
        cancel_quiet(b["id"])
        cancel_quiet(r2_.json["id"])

    @case("CTT-9", "CA3 reservationExpiresAt = createdAt + 900 s exactement (STANDARD)")
    def _():
        r = create_ok(1, "FRANCE", [(1, 1)])
        d = ts(r.json["reservationExpiresAt"]) - ts(r.json["createdAt"])
        eq(d, timedelta(seconds=900), "ecart")
        cancel_quiet(r.json["id"])

    @case("CTT-9", "REGLE CACHEE 2 non implementee : un VIP garde 15 min de reservation (pas 30)")
    def _():
        for cust in (1, 2, 3):
            r = create_ok(cust, "FRANCE", [(1, 1)])
            d = ts(r.json["reservationExpiresAt"]) - ts(r.json["createdAt"])
            eq(d, timedelta(minutes=15), f"ecart client {cust}")
            cancel_quiet(r.json["id"])

    @case("CTT-9", "CA4/CA5 statut client, prix et poids copies depuis le catalogue (VIP, P4)")
    def _():
        r = create_ok(3, "EUROPE", [(4, 1)])
        eq(r.json["customer"]["status"], "VIP", "statut client")
        eq(r.json["lines"][0]["unitPrice"], D("189.90"), "prix")
        eq(r.json["lines"][0]["unitWeightKg"], D("2.500"), "poids")
        cancel_quiet(r.json["id"])

    @case("CTT-9", "CA7/CA8 stock exactement suffisant puis refus 409 INSUFFICIENT_STOCK (productId, requested, available)")
    def _():
        s = stock(5)
        if s < 1:
            raise Skip("produit 5 sans stock au depart")
        r = create_ok(1, "FRANCE", [(5, s)])
        eq(stock(5), 0, "stock tombe a 0")
        r2_ = create(1, "FRANCE", [(5, 1)])
        problem(r2_, 409, "INSUFFICIENT_STOCK", productId=5, requestedQuantity=1, availableQuantity=0)
        check("location" not in r2_.headers, "Location sur un refus")
        eq(stock(5), 0, "stock jamais negatif")
        cancel_quiet(r.json["id"])
        eq(stock(5), s, "stock rendu")

    @case("CTT-9", "CA8 stock insuffisant d'une unite : 409, rien reserve")
    def _():
        s = stock(5)
        r = create(1, "FRANCE", [(5, s + 1)])
        problem(r, 409, "INSUFFICIENT_STOCK", productId=5, requestedQuantity=s + 1, availableQuantity=s)
        eq(stock(5), s, "stock inchange")

    @case("CTT-9", "CA9 plusieurs lignes dont une insuffisante : aucune reservation (P1 et P2 inchanges)")
    def _():
        s1, s2, s5 = stock(1), stock(2), stock(5)
        r = create(1, "FRANCE", [(2, 1), (5, s5 + 1), (1, 1)])
        problem(r, 409, "INSUFFICIENT_STOCK", productId=5)
        eq((stock(1), stock(2), stock(5)), (s1, s2, s5), "stocks")
        n0 = get("/customers/1/orders?size=1").json["totalElements"]
        create(1, "FRANCE", [(2, 1), (5, s5 + 1)])
        eq(get("/customers/1/orders?size=1").json["totalElements"], n0, "aucune commande creee")

    @case("CTT-9", "CA10 derniere unite demandee par 5 requetes simultanees : une seule reussit")
    def _():
        s = stock(5)
        if s < 1:
            raise Skip("produit 5 sans stock au depart")
        pre = None
        if s > 1:
            pre = create_ok(1, "FRANCE", [(5, s - 1)])
        res = parallel([lambda: create(1, "FRANCE", [(5, 1)]) for _ in range(5)])
        codes = sorted(x.status for x in res)
        eq(codes, [201, 409, 409, 409, 409], "statuts")
        for x in res:
            if x.status == 409:
                eq(x.json["code"], "INSUFFICIENT_STOCK", "code")
        eq(stock(5), 0, "stock a 0, jamais negatif")
        for x in res:
            if x.status == 201:
                cancel_quiet(x.json["id"])
        if pre:
            cancel_quiet(pre.json["id"])
        eq(stock(5), s, "stock restaure")

    @case("CTT-9", "CA11 plusieurs unites par requete : stock jamais negatif (P5, 4 requetes de 1 unite sur 2 en stock)")
    def _():
        s = stock(5)
        res = parallel([lambda: create(1, "EUROPE", [(5, 1)]) for _ in range(s + 2)])
        ok = [x for x in res if x.status == 201]
        eq(len(ok), s, "nombre de succes = stock")
        check(all(x.status in (201, 409) for x in res), "statut inattendu")
        eq(stock(5), 0, "stock")
        for x in ok:
            cancel_quiet(x.json["id"])
        eq(stock(5), s, "stock restaure")

    @case("CTT-9", "CA12 deux commandes a lignes en ordre inverse, 10 tours : aucun interblocage, que des 201")
    def _():
        for _ in range(10):
            res = parallel([lambda: create(1, "FRANCE", [(1, 1), (2, 1)]), lambda: create(1, "FRANCE", [(2, 1), (1, 1)])])
            eq([x.status for x in res], [201, 201], "statuts")
            for x in res:
                cancel_quiet(x.json["id"])

    base = {"customerId": 1, "shippingZone": "FRANCE", "lines": [{"productId": 1, "quantity": 1}]}

    def variant(**over):
        b = json.loads(json.dumps(base))
        for k, v in over.items():
            if v is ...:
                b.pop(k, None)
            else:
                b[k] = v
        return b

    def invalid(body, field):
        s1 = stock(1) if CFG["db"] else None
        r = post("/orders", body)
        problem_400(r, field)
        check("location" not in r.headers, "Location sur 400")
        if s1 is not None:
            eq(stock(1), s1, "stock inchange")

    @case("CTT-9", "CA13 aucune ligne : [] / absent / null -> 400 VALIDATION_ERROR (lines)")
    def _():
        for v in ([], ..., None):
            invalid(variant(lines=v), "lines")

    @case("CTT-9", "CA14 quantite 0, -1, absente ou ligne sans productId -> 400 (quantity / productId)")
    def _():
        invalid(variant(lines=[{"productId": 1, "quantity": 0}]), "quantity")
        invalid(variant(lines=[{"productId": 1, "quantity": -1}]), "quantity")
        invalid(variant(lines=[{"productId": 1}]), "quantity")
        invalid(variant(lines=[{"quantity": 1}]), "productId")

    @case("CTT-9", "CA15 produit en double -> 400, rien reserve")
    def _():
        invalid(variant(lines=[{"productId": 1, "quantity": 1}, {"productId": 1, "quantity": 2}]), "lines")

    @case("CTT-9", "CA16 zone absente / MARS / vide / null / 'france' (casse) -> 400 (shippingZone)")
    def _():
        for v in (..., "MARS", "", None, "france"):
            invalid(variant(shippingZone=v), "shippingZone")

    @case("CTT-9", "CA17 customerId absent ou null -> 400 (et non 422)")
    def _():
        for v in (..., None):
            invalid(variant(customerId=v), "customerId")

    @case("CTT-9", "CA18 produit inconnu -> 422 UNKNOWN_PRODUCT, rien reserve ; plus petit id inconnu cite")
    def _():
        s1 = stock(1)
        r = post("/orders", variant(lines=[{"productId": 1, "quantity": 2}, {"productId": 999999, "quantity": 1}]))
        problem(r, 422, "UNKNOWN_PRODUCT", productId=999999)
        check("999999" in r.json["detail"], "detail sans l'id")
        eq(stock(1), s1, "stock inchange")
        r = post("/orders", variant(lines=[{"productId": 999999, "quantity": 1}, {"productId": 999998, "quantity": 1}]))
        problem(r, 422, "UNKNOWN_PRODUCT", productId=999998)

    @case("CTT-9", "CA19 client inconnu -> 422 UNKNOWN_CUSTOMER (et non 404)")
    def _():
        s1 = stock(1)
        r = post("/orders", variant(customerId=999999))
        problem(r, 422, "UNKNOWN_CUSTOMER", customerId=999999)
        check("999999" in r.json["detail"], "detail sans l'id")
        eq(stock(1), s1, "stock inchange")

    @case("CTT-9", "Priorites : 400 avant 422 (client inconnu + quantite 0 -> 400), 422 avant 409")
    def _():
        problem_400(post("/orders", variant(customerId=999999, lines=[{"productId": 1, "quantity": 0}])), "quantity")
        s5 = stock(5)
        problem(post("/orders", variant(customerId=999999, lines=[{"productId": 5, "quantity": s5 + 1}])), 422, "UNKNOWN_CUSTOMER")
        problem(post("/orders", variant(lines=[{"productId": 5, "quantity": s5 + 1}, {"productId": 999999, "quantity": 1}])),
                422, "UNKNOWN_PRODUCT")

    @case("CTT-9", "Toutes les erreurs de contraintes listees d'un coup (lines vide + zone absente + customerId absent)")
    def _():
        r = post("/orders", {"lines": []})
        b = problem(r, 400, "VALIDATION_ERROR")
        fields = " ".join(e["field"] for e in b["errors"])
        for f in ("lines", "shippingZone", "customerId"):
            check(f in fields, f"{f} absent de {fields}")

    @case("CTT-9", "JSON strict : \"quantity\":\"2\", 1.5, JSON illisible, zone inconnue -> 400 ; type de contenu -> 415")
    def _():
        for raw in ('{"customerId":1,"shippingZone":"FRANCE","lines":[{"productId":1,"quantity":"2"}]}',
                    '{"customerId":1,"shippingZone":"FRANCE","lines":[{"productId":1,"quantity":1.5}]}',
                    '{"customerId":"1","shippingZone":"FRANCE","lines":[{"productId":1,"quantity":1}]}',
                    '{bad json', '', '[]'):
            r = post("/orders", raw=raw)
            problem(r, 400, "VALIDATION_ERROR")
        r = post("/orders", raw="x", content_type="text/plain")
        problem(r, 415, "UNSUPPORTED_MEDIA_TYPE")

    @case("CTT-9", "CA20 format ProblemDetail (400, 409, 422) : problem+json, status, title, detail, code, sans fuite technique")
    def _():
        problem_400(post("/orders", variant(lines=[])), "lines")
        problem(post("/orders", variant(lines=[{"productId": 5, "quantity": stock(5) + 1}])), 409, "INSUFFICIENT_STOCK")
        problem(post("/orders", variant(customerId=999999)), 422, "UNKNOWN_CUSTOMER")

    @case("CTT-9", "CA21 VIP 1xP4 : format 2 decimales dans le texte brut, remises positives")
    def _():
        r = create_ok(3, "FRANCE", [(4, 1)])
        check_shape(r)
        check('"subtotal":189.90' in r.text and '"customerDiscount":18.99' in r.text and '"shippingFee":0.00' in r.text,
              r.text)
        cancel_quiet(r.json["id"])

    @case("CTT-9", "Routes : GET /orders -> 405 ; route inconnue -> 404 NOT_FOUND")
    def _():
        problem(get("/orders"), 405, "METHOD_NOT_ALLOWED")
        problem(get("/inconnue"), 404, "NOT_FOUND")


# =========================================================================== CTT-15 : consultation

def run_consultation():
    @case("CTT-15", "CA1/CA3/CA4 GET /orders/{id} : 200, corps identique a la creation, 2 decimales, montants figes")
    def _():
        r = create_ok(2, "EUROPE", [(2, 1), (3, 1)])
        g = get(f"/orders/{r.json['id']}")
        eq(g.status, 200, "statut")
        eq(g.text, r.text, "corps GET = corps POST")
        check_shape(g)
        eq(g.headers["content-type"].split(";")[0], "application/json", "content-type")
        cancel_quiet(r.json["id"])

    @case("CTT-15", "CA2 statut client lu tel qu'enregistre (VIP / PREMIUM / STANDARD)")
    def _():
        for cust in (1, 2, 3):
            r = create_ok(cust, "FRANCE", [(1, 1)])
            eq(get(f"/orders/{r.json['id']}").json["customer"], {"id": cust, "status": CUSTOMERS[cust][0]}, "client")
            cancel_quiet(r.json["id"])

    @case("CTT-15", "CA5 commande inexistante : 404 ORDER_NOT_FOUND avec orderId")
    def _():
        r = get("/orders/9223372036854775807")
        problem(r, 404, "ORDER_NOT_FOUND", orderId=9223372036854775807)
        check("9223372036854775807" in r.json["detail"], "detail sans l'id")
        problem(get("/orders/999999999"), 404, "ORDER_NOT_FOUND", orderId=999999999)

    @case("CTT-15", "CA6/CA7 + lecture stricte : abc, 1.5, 1e3, 0x1, 0x10, #10, ' 1', '1 ', hors Long -> 400 'must be an integer' ; 0, -1 -> 400 'must be greater than 0'")
    def _():
        bad_id_checks("GET", "/orders/{}")

    @case("CTT-15", "Lecture stricte : +id encode (%2B) accepte -> 200")
    def _():
        r = create_ok(1, "FRANCE", [(1, 1)])
        g = get(f"/orders/%2B{r.json['id']}")
        eq(g.status, 200, "statut")
        eq(g.json["id"], r.json["id"], "id")
        cancel_quiet(r.json["id"])

    @case("CTT-15", "CA10 route inconnue -> 404 NOT_FOUND ; DELETE /orders/{id} -> 405 ; commande inchangee")
    def _():
        r = create_ok(1, "FRANCE", [(1, 1)])
        oid = r.json["id"]
        problem(get("/orders/1/inconnu"), 404, "NOT_FOUND")
        problem(http_call("DELETE", f"/orders/{oid}"), 405, "METHOD_NOT_ALLOWED")
        problem(http_call("PUT", f"/orders/{oid}", body={}), 405, "METHOD_NOT_ALLOWED")
        eq(get(f"/orders/{oid}").text, r.text, "commande inchangee")
        cancel_quiet(oid)

    @case("CTT-15", "CA9 erreurs : ProblemDetail sans fuite technique ; jamais de 500")
    def _():
        for p in ("/orders/abc", "/orders/0", "/orders/9223372036854775807"):
            r = get(p)
            check(r.status in (400, 404), f"{p} -> {r.status}")
            check(r.headers["content-type"].startswith("application/problem+json"), "content-type")


# =========================================================================== CTT-16 : liste d'un client

def listing(cid, qs=""):
    return get(f"/customers/{cid}/orders{qs}")


def run_list():
    state = {}

    @case("CTT-16", "CA1/CA5 enveloppe, taille 20 par defaut, tri par date decroissante, 21 commandes creees (client 1)")
    def _():
        t0 = listing(1).json["totalElements"]
        ids = [create_ok(1, "FRANCE", [(1, 1)]).json["id"] for _ in range(21)]
        state["ids"] = ids
        r = listing(1)
        eq(r.status, 200, "statut")
        b = r.json
        eq(set(b.keys()), {"content", "page", "size", "totalElements", "totalPages"}, "cles de l'enveloppe")
        eq((b["page"], b["size"]), (0, 20), "page/size par defaut")
        eq(len(b["content"]), 20, "20 elements")
        eq(b["totalElements"], t0 + 21, "totalElements")
        eq(b["totalPages"], math.ceil((t0 + 21) / 20), "totalPages")
        eq([o["id"] for o in b["content"]], ids[::-1][:20], "les 20 plus recentes, ordre decroissant")
        for o in b["content"]:
            eq(o["customer"]["id"], 1, "isolation entre clients")

    @case("CTT-16", "CA4 chaque element de content est identique (texte JSON) a GET /orders/{id}")
    def _():
        r = listing(1, "?size=5")
        for o in r.json["content"]:
            g = get(f"/orders/{o['id']}")
            check(g.text in r.text, f"commande {o['id']} differe de son GET")

    @case("CTT-16", "CA6 bornes : size=1 (page 0 et derniere), page vide au-dela, size=100, page=2 sans element")
    def _():
        total = listing(1).json["totalElements"]
        b = listing(1, "?size=1").json
        eq((len(b["content"]), b["totalElements"], b["totalPages"], b["size"]), (1, total, total, 1), "size=1")
        b = listing(1, f"?size=1&page={total - 1}").json
        eq(len(b["content"]), 1, "derniere page de size=1")
        b = listing(1, f"?size=1&page={total}").json
        eq((b["content"], b["totalElements"], b["page"]), ([], total, total), "premiere page vide")
        b = listing(1, "?size=100").json
        eq(len(b["content"]), min(100, total), "size=100")
        eq(b["totalPages"], math.ceil(total / 100), "totalPages size=100")
        b = listing(1, "?page=100000").json
        eq((b["content"], b["totalElements"], b["page"], b["size"]), ([], total, 100000, 20), "page au-dela de la fin")

    @case("CTT-16", "CA1 tri global date decroissante puis id decroissant sur 100 elements ; pages sans doublon ni oubli")
    def _():
        total = listing(1).json["totalElements"]
        everything = []
        page = 0
        while len(everything) < min(total, 60):
            b = listing(1, f"?size=20&page={page}").json
            everything += b["content"]
            page += 1
        keys = [(ts(o["createdAt"]), o["id"]) for o in everything]
        eq(keys, sorted(keys, reverse=True), "ordre (createdAt, id) decroissant")
        eq(len({o["id"] for o in everything}), len(everything), "doublons entre pages")

    @case("CTT-16", "CA2 depart a date identique (dates reculees de deux de nos commandes) : id decroissant, y compris a la frontiere de page")
    def _():
        need_db()
        a = create_ok(2, "FRANCE", [(1, 1)]).json["id"]
        b = create_ok(2, "FRANCE", [(1, 1)]).json["id"]
        c = create_ok(2, "FRANCE", [(1, 1)]).json["id"]
        psql(f"update orders set created_at = (select min(created_at) from orders where id in ({a},{b},{c})) - interval '1 second', "
             f"reservation_expires_at = (select min(created_at) from orders where id in ({a},{b},{c})) - interval '1 second' + interval '15 minutes' "
             f"where id in ({a},{b})")
        ids = [o["id"] for o in listing(2, "?size=100").json["content"]]
        eq([i for i in ids if i in (a, b, c)], [c, b, a], "ordre c (plus recente), puis b, a a date egale")
        pos = ids.index(b)
        p1 = listing(2, f"?size=1&page={pos}").json["content"]
        p2 = listing(2, f"?size=1&page={pos + 1}").json["content"]
        eq((p1[0]["id"], p2[0]["id"]), (b, a), "b et a separees par la frontiere de page")
        t1 = [o["id"] for o in listing(2, "?size=100").json["content"]]
        eq(t1, ids, "deux appels identiques")

    @case("CTT-16", "CA3 client connu sans commande : 200 + contenu vide (seulement si un client de demonstration n'a aucune commande)")
    def _():
        for cid in (1, 2, 3):
            b = listing(cid).json
            if b["totalElements"] == 0:
                eq(b, {"content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0}, "enveloppe vide")
                return
        raise Skip("les 3 clients de demonstration ont deja des commandes et aucune API ne cree de client")

    @case("CTT-16", "CA7 parametres invalides : page=-1/abc/1.5, size=0/-1/101/abc -> 400 avec le champ en cause")
    def _():
        for qs, field in (("?page=-1", "page"), ("?page=abc", "page"), ("?page=1.5", "page"), ("?size=0", "size"),
                          ("?size=-1", "size"), ("?size=101", "size"), ("?size=abc", "size")):
            problem_400(listing(1, qs), field)

    @case("CTT-16", "Parametre repete -> 400 ; parametres inconnus, ?id= et en-tetes ignores -> 200")
    def _():
        check(listing(1, "?page=1&page=2").status == 400, "page repete")
        check(listing(1, "?size=5&size=6").status == 400, "size repete")
        base = listing(1, "?size=3")
        for qs in ("?size=3&foo=bar", "?size=3&id=9", "?size=3&sort=id,asc"):
            eq(listing(1, qs).text, base.text, f"parametre ignore {qs}")
        r = get("/customers/1/orders?size=3", headers={"X-Customer-Id": "2", "Accept-Language": "fr"})
        eq(r.text, base.text, "en-tetes ignores")

    @case("CTT-16", "CA8 client inconnu : 404 CUSTOMER_NOT_FOUND avec customerId, quelle que soit la page")
    def _():
        for qs in ("", "?page=0&size=5", "?page=3"):
            r = listing(9223372036854775807, qs)
            problem(r, 404, "CUSTOMER_NOT_FOUND", customerId=9223372036854775807)
        problem(listing(999999), 404, "CUSTOMER_NOT_FOUND", customerId=999999)

    @case("CTT-16", "CA9 identifiant d'URL : lecture stricte (400) ; parametres invalides avant client inconnu ; id invalide + size=0 -> erreurs id et size")
    def _():
        bad_id_checks("GET", "/customers/{}/orders")
        problem_400(listing(999999, "?size=0"), "size")
        b = problem_400(listing("abc", "?size=0"), "id")
        check(any("id" in e["field"] for e in b["errors"]), "id absent")
        eq(listing("%2B1", "?size=1").status, 200, "+1 encode accepte")

    @case("CTT-16", "CA10 POST /customers/{id}/orders -> 405 METHOD_NOT_ALLOWED")
    def _():
        problem(http_call("POST", "/customers/1/orders", body={}), 405, "METHOD_NOT_ALLOWED")

    for oid in state.get("ids", []):
        cancel_quiet(oid)


# =========================================================================== CTT-10 : confirmation

def expired_pending(customer, lines, seconds, attempts=3):
    """Create a PENDING order and age it; retry if the expiry job (60 s) cancels it before we look."""
    for _ in range(attempts):
        r = create_ok(customer, "FRANCE", lines)
        oid = r.json["id"]
        age([oid], seconds)
        if get(f"/orders/{oid}").json["status"] == "PENDING":
            return oid, r
    raise AssertionError("le job d'expiration a traite la commande avant la verification (3 tentatives)")


def run_confirm():
    @case("CTT-10", "CA1 confirmation nominale : 200, CONFIRMED, echeance null, stock inchange")
    def _():
        s = stock(2)
        r = create_ok(1, "FRANCE", [(2, 2)])
        c = post(f"/orders/{r.json['id']}/confirm")
        eq(c.status, 200, c.text[:200])
        check_shape(c)
        eq(c.json["status"], "CONFIRMED", "statut")
        eq(c.json["reservationExpiresAt"], None, "echeance")
        eq(c.json["cancellationReason"], None, "raison")
        eq(c.json["amount"], r.json["amount"], "montants inchanges")
        eq(stock(2), s - 2, "stock reste reserve")
        eq(get(f"/orders/{r.json['id']}").json["status"], "CONFIRMED", "relecture")
        cancel_quiet(r.json["id"])

    @case("CTT-10", "CA2 limite haute : commande de 14 min (reservation encore valide) -> 200")
    def _():
        r = create_ok(1, "FRANCE", [(1, 1)])
        age([r.json["id"]], 14 * 60)
        c = post(f"/orders/{r.json['id']}/confirm")
        eq(c.status, 200, c.text[:200])
        cancel_quiet(r.json["id"])

    @case("CTT-10", "CA3-CA5 apres 15 min : 409 RESERVATION_EXPIRED sans rien ecrire (PENDING, stock, echeance), relance identique, GET ne change rien")
    def _():
        s1, s3 = stock(1), stock(3)
        oid, r = expired_pending(1, [(3, 1), (1, 1)], 15 * 60 + 5)
        before = get(f"/orders/{oid}")
        c = post(f"/orders/{oid}/confirm")
        problem(c, 409, "RESERVATION_EXPIRED", orderId=oid)
        check("can no longer be confirmed" in c.json["detail"], c.json["detail"])
        after = get(f"/orders/{oid}")
        eq(after.json["status"], "PENDING", "reste PENDING (refus sans ecriture)")
        eq(after.text, before.text, "commande inchangee")
        eq((stock(1), stock(3)), (s1 - 1, s3 - 1), "stock inchange")
        c2 = post(f"/orders/{oid}/confirm")
        problem(c2, 409, "RESERVATION_EXPIRED", orderId=oid)
        eq(get(f"/orders/{oid}").json["status"], "PENDING", "toujours PENDING apres relance")
        # restore the stock through the customer cancellation (PENDING is cancellable, CTT-11 CA4)
        cancel_quiet(oid)

    @case("CTT-10", "CA7 deja CONFIRMED : 409 INVALID_ORDER_STATUS (currentStatus CONFIRMED), meme apres 15 min ; message exact")
    def _():
        r = create_ok(1, "FRANCE", [(1, 1)])
        oid = r.json["id"]
        eq(post(f"/orders/{oid}/confirm").status, 200, "1re confirmation")
        c = post(f"/orders/{oid}/confirm")
        problem(c, 409, "INVALID_ORDER_STATUS", orderId=oid, currentStatus="CONFIRMED")
        eq(c.json["detail"], f"Order {oid} is CONFIRMED: only a PENDING order can be confirmed.", "detail")
        age([oid], 16 * 60)
        problem(post(f"/orders/{oid}/confirm"), 409, "INVALID_ORDER_STATUS", currentStatus="CONFIRMED")
        cancel_quiet(oid)

    @case("CTT-10", "CA8 / CTT-11 CA7 annulee par le client : confirmer -> 409 INVALID_ORDER_STATUS (pas RESERVATION_EXPIRED), meme apres 15 min")
    def _():
        s = stock(1)
        r = create_ok(1, "FRANCE", [(1, 1)])
        oid = r.json["id"]
        eq(post(f"/orders/{oid}/cancel").status, 200, "annulation")
        c = post(f"/orders/{oid}/confirm")
        problem(c, 409, "INVALID_ORDER_STATUS", orderId=oid, currentStatus="CANCELLED")
        eq(c.json["detail"], f"Order {oid} is CANCELLED: only a PENDING order can be confirmed.", "detail")
        age([oid], 16 * 60)
        problem(post(f"/orders/{oid}/confirm"), 409, "INVALID_ORDER_STATUS", currentStatus="CANCELLED")
        c3 = get(f"/orders/{oid}").json
        eq((c3["status"], c3["cancellationReason"], c3["reservationExpiresAt"]), ("CANCELLED", "CUSTOMER_REQUEST", None), "inchange")
        eq(stock(1), s, "stock inchange")

    @case("CTT-10", "CA9 + lecture stricte : identifiants invalides -> 400 ; inconnu -> 404 ORDER_NOT_FOUND avec orderId")
    def _():
        bad_id_checks("POST", "/orders/{}/confirm")
        problem(post("/orders/9223372036854775807/confirm"), 404, "ORDER_NOT_FOUND", orderId=9223372036854775807)
        problem(post("/orders/999999999/confirm"), 404, "ORDER_NOT_FOUND", orderId=999999999)

    @case("CTT-10", "CA10 GET/DELETE /confirm -> 405 ; /confirmx -> 404 NOT_FOUND ; la commande reste PENDING")
    def _():
        r = create_ok(1, "FRANCE", [(1, 1)])
        oid = r.json["id"]
        problem(get(f"/orders/{oid}/confirm"), 405, "METHOD_NOT_ALLOWED")
        problem(http_call("DELETE", f"/orders/{oid}/confirm"), 405, "METHOD_NOT_ALLOWED")
        problem(post(f"/orders/{oid}/confirmx"), 404, "NOT_FOUND")
        eq(get(f"/orders/{oid}").json["status"], "PENDING", "statut")
        cancel_quiet(oid)

    @case("CTT-10", "CA13 / CTT-18 CA1 deux confirmations simultanees (5 tours) : une 200, l'autre 409 INVALID_ORDER_STATUS, jamais CONCURRENT_MODIFICATION")
    def _():
        s = stock(2)
        for _ in range(5):
            r = create_ok(1, "FRANCE", [(2, 2)])
            oid = r.json["id"]
            res = parallel([lambda: post(f"/orders/{oid}/confirm"), lambda: post(f"/orders/{oid}/confirm")])
            eq(sorted(x.status for x in res), [200, 409], "statuts")
            loser = next(x for x in res if x.status == 409)
            problem(loser, 409, "INVALID_ORDER_STATUS", currentStatus="CONFIRMED")
            eq(get(f"/orders/{oid}").json["status"], "CONFIRMED", "etat final")
            cancel_quiet(oid)
        eq(stock(2), s, "stock restaure")

    @case("CTT-10", "CA14 deux confirmations simultanees d'une commande expiree : deux refus RESERVATION_EXPIRED, rien d'ecrit")
    def _():
        oid, r = expired_pending(1, [(1, 1)], 15 * 60 + 5)
        res = parallel([lambda: post(f"/orders/{oid}/confirm"), lambda: post(f"/orders/{oid}/confirm")])
        for x in res:
            problem(x, 409, "RESERVATION_EXPIRED")
        eq(get(f"/orders/{oid}").json["status"], "PENDING", "reste PENDING")
        cancel_quiet(oid)


# =========================================================================== CTT-11 : annulation

def run_cancel():
    @case("CTT-11", "CA1 annulation d'une PENDING a plusieurs produits : 200, CANCELLED/CUSTOMER_REQUEST, echeance null, stock rendu exactement")
    def _():
        s1, s2, s3 = stock(1), stock(2), stock(3)
        r = create_ok(2, "EUROPE", [(3, 1), (1, 2), (2, 3)])
        eq((stock(1), stock(2), stock(3)), (s1 - 2, s2 - 3, s3 - 1), "stock reserve")
        c = post(f"/orders/{r.json['id']}/cancel")
        eq(c.status, 200, c.text[:200])
        check_shape(c)
        eq((c.json["status"], c.json["cancellationReason"], c.json["reservationExpiresAt"]),
           ("CANCELLED", "CUSTOMER_REQUEST", None), "etat")
        eq(c.json["amount"], r.json["amount"], "montants inchanges")
        eq((stock(1), stock(2), stock(3)), (s1, s2, s3), "stock rendu")
        eq(get(f"/orders/{r.json['id']}").json["status"], "CANCELLED", "relecture")

    @case("CTT-11", "CA2 annulation d'une CONFIRMED : 200, stock rendu")
    def _():
        s = stock(4)
        r = create_ok(3, "FRANCE", [(4, 2)])
        eq(post(f"/orders/{r.json['id']}/confirm").status, 200, "confirmation")
        eq(stock(4), s - 2, "reserve")
        c = post(f"/orders/{r.json['id']}/cancel")
        eq(c.status, 200, c.text[:200])
        eq((c.json["status"], c.json["cancellationReason"]), ("CANCELLED", "CUSTOMER_REQUEST"), "etat")
        eq(stock(4), s, "stock rendu")

    @case("CTT-11", "CA3 fenetre de 24 h : CONFIRMED a 24 h + 5 s -> 409 CANCELLATION_WINDOW_EXPIRED sans ecriture ; a 23 h 59 -> 200 (24 h pile non reproductible)")
    def _():
        s1 = stock(1)
        old = create_ok(1, "FRANCE", [(1, 1)])
        ok = create_ok(1, "FRANCE", [(1, 1)])
        for o in (old, ok):
            eq(post(f"/orders/{o.json['id']}/confirm").status, 200, "confirmation")
        age([old.json["id"]], 24 * 3600 + 5)
        age([ok.json["id"]], 23 * 3600 + 59 * 60)
        c = post(f"/orders/{old.json['id']}/cancel")
        problem(c, 409, "CANCELLATION_WINDOW_EXPIRED", orderId=old.json["id"])
        g = get(f"/orders/{old.json['id']}").json
        eq(g["status"], "CONFIRMED", "statut inchange")
        eq(g["cancellationReason"], None, "raison")
        eq(stock(1), s1 - 2, "stock inchange")
        c2 = post(f"/orders/{ok.json['id']}/cancel")
        eq(c2.status, 200, c2.text[:200])
        eq(stock(1), s1 - 1, "stock de la commande a 23 h 59 rendu")

    @case("CTT-11", "CA4 PENDING dont la reservation est echue mais non traitee : annulation acceptee (200), stock rendu une fois")
    def _():
        s = stock(3)
        oid, r = expired_pending(1, [(3, 1)], 16 * 60)
        c = post(f"/orders/{oid}/cancel")
        eq(c.status, 200, c.text[:200])
        eq((c.json["status"], c.json["cancellationReason"]), ("CANCELLED", "CUSTOMER_REQUEST"), "etat")
        eq(stock(3), s, "stock rendu")

    @case("CTT-11", "CA5 deja CANCELLED : 409 INVALID_ORDER_STATUS (statut verifie avant la fenetre), meme apres 25 h ; stock rendu une seule fois")
    def _():
        s = stock(2)
        r = create_ok(1, "FRANCE", [(2, 1)])
        oid = r.json["id"]
        eq(post(f"/orders/{oid}/cancel").status, 200, "1re annulation")
        c = post(f"/orders/{oid}/cancel")
        problem(c, 409, "INVALID_ORDER_STATUS", orderId=oid, currentStatus="CANCELLED")
        eq(c.json["detail"], f"Order {oid} is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.", "detail")
        age([oid], 25 * 3600)
        problem(post(f"/orders/{oid}/cancel"), 409, "INVALID_ORDER_STATUS", currentStatus="CANCELLED")
        eq(get(f"/orders/{oid}").json["cancellationReason"], "CUSTOMER_REQUEST", "raison inchangee")
        eq(stock(2), s, "stock jamais rendu deux fois")

    @case("CTT-11", "CA6 identifiants invalides -> 400 ; inconnu -> 404 ; GET/DELETE -> 405 ; /cancelx -> 404 NOT_FOUND ; commande intacte")
    def _():
        bad_id_checks("POST", "/orders/{}/cancel")
        problem(post("/orders/9223372036854775807/cancel"), 404, "ORDER_NOT_FOUND", orderId=9223372036854775807)
        problem(post("/orders/999999999/cancel"), 404, "ORDER_NOT_FOUND", orderId=999999999)
        r = create_ok(1, "FRANCE", [(1, 1)])
        oid = r.json["id"]
        problem(get(f"/orders/{oid}/cancel"), 405, "METHOD_NOT_ALLOWED")
        problem(http_call("DELETE", f"/orders/{oid}/cancel"), 405, "METHOD_NOT_ALLOWED")
        problem(post(f"/orders/{oid}/cancelx"), 404, "NOT_FOUND")
        eq(get(f"/orders/{oid}").json["status"], "PENDING", "statut")
        cancel_quiet(oid)

    @case("CTT-11", "CA7 annuler puis confirmer -> 409 INVALID_ORDER_STATUS ; confirmer puis annuler -> 200")
    def _():
        r = create_ok(1, "FRANCE", [(1, 1)])
        oid = r.json["id"]
        eq(post(f"/orders/{oid}/cancel").status, 200, "annulation")
        problem(post(f"/orders/{oid}/confirm"), 409, "INVALID_ORDER_STATUS", currentStatus="CANCELLED")
        r = create_ok(1, "FRANCE", [(1, 1)])
        oid = r.json["id"]
        eq(post(f"/orders/{oid}/confirm").status, 200, "confirmation")
        eq(post(f"/orders/{oid}/cancel").status, 200, "annulation apres confirmation")

    @case("CTT-11", "CA8 / CTT-19 CA1 deux annulations simultanees (5 tours) : une 200, l'autre 409 INVALID_ORDER_STATUS, stock rendu une seule fois")
    def _():
        s = stock(2)
        for _ in range(5):
            r = create_ok(1, "FRANCE", [(2, 2)])
            oid = r.json["id"]
            res = parallel([lambda: post(f"/orders/{oid}/cancel"), lambda: post(f"/orders/{oid}/cancel")])
            eq(sorted(x.status for x in res), [200, 409], "statuts")
            problem(next(x for x in res if x.status == 409), 409, "INVALID_ORDER_STATUS", currentStatus="CANCELLED")
            eq(get(f"/orders/{oid}").json["status"], "CANCELLED", "etat final")
        eq(stock(2), s, "stock rendu exactement une fois par commande (jamais s + 2)")

    @case("CTT-19", "CA2/CA3 annulation et confirmation simultanees (8 tours) : etat final CANCELLED, stock rendu une seule fois, jamais de 500 ni de conflit")
    def _():
        s = stock(2)
        seen = set()
        for _ in range(8):
            r = create_ok(1, "FRANCE", [(2, 2)])
            oid = r.json["id"]
            res = parallel([lambda: post(f"/orders/{oid}/confirm"), lambda: post(f"/orders/{oid}/cancel")])
            conf, canc = res
            eq(canc.status, 200, f"l'annulation reussit toujours (PENDING ou CONFIRMED) : {canc.text[:150]}")
            if conf.status == 200:
                seen.add("confirmation d'abord")
            else:
                problem(conf, 409, "INVALID_ORDER_STATUS", currentStatus="CANCELLED")
                seen.add("annulation d'abord")
            eq(get(f"/orders/{oid}").json["status"], "CANCELLED", "etat final")
        eq(stock(2), s, "stock restaure exactement")
        print(f"      (entrelacements observes : {sorted(seen)})")


# =========================================================================== CTT-18 / CTT-19 : verrous (attente d'un verrou de ligne)

def hold_lock(oid, seconds):
    sql = f"begin; select id from orders where id = {int(oid)} for no key update; select pg_sleep({int(seconds)}); commit;"
    cmd = ["docker", "exec", CFG["container"], "psql", "-U", CFG["db_user"], "-d", CFG["db_name"], "-qc", sql]
    return subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def run_locks():
    for action, story in (("confirm", "CTT-18"), ("cancel", "CTT-19")):
        @case(story, f"CA2 une transaction tient le verrou de la commande : {action} attend (>= 2 s) puis aboutit (200)")
        def _():
            need_db()
            r = create_ok(1, "FRANCE", [(1, 1)])
            oid = r.json["id"]
            p = hold_lock(oid, 5)
            time.sleep(1.5)
            t0 = time.time()
            c = post(f"/orders/{oid}/{action}")
            dt = time.time() - t0
            p.wait(timeout=30)
            eq(c.status, 200, c.text[:200])
            check(dt >= 2.0, f"la requete n'a pas attendu le verrou ({dt:.2f} s)")
            eq(c.json["status"], "CONFIRMED" if action == "confirm" else "CANCELLED", "etat")
            cancel_quiet(oid)

    @case("CTT-18", "CA2 deux requetes concurrentes derriere un verrou externe : confirm + confirm -> 200 puis 409 INVALID_ORDER_STATUS (relecture a jour)")
    def _():
        need_db()
        r = create_ok(1, "FRANCE", [(1, 1)])
        oid = r.json["id"]
        p = hold_lock(oid, 4)
        time.sleep(1.5)
        res = parallel([lambda: post(f"/orders/{oid}/confirm"), lambda: post(f"/orders/{oid}/confirm")])
        p.wait(timeout=30)
        eq(sorted(x.status for x in res), [200, 409], "statuts")
        problem(next(x for x in res if x.status == 409), 409, "INVALID_ORDER_STATUS", currentStatus="CONFIRMED")
        cancel_quiet(oid)

    @case("CTT-19", "CA1 deux annulations derriere un verrou externe : 200 puis 409 INVALID_ORDER_STATUS, stock rendu une seule fois")
    def _():
        need_db()
        s = stock(1)
        r = create_ok(1, "FRANCE", [(1, 3)])
        oid = r.json["id"]
        p = hold_lock(oid, 4)
        time.sleep(1.5)
        res = parallel([lambda: post(f"/orders/{oid}/cancel"), lambda: post(f"/orders/{oid}/cancel")])
        p.wait(timeout=30)
        eq(sorted(x.status for x in res), [200, 409], "statuts")
        problem(next(x for x in res if x.status == 409), 409, "INVALID_ORDER_STATUS", currentStatus="CANCELLED")
        eq(stock(1), s, "stock rendu une seule fois")

    @case("CTT-18/19", "Absence d'interblocage : 6 transactions croisees (create/confirm/cancel sur 2 produits) en 8 tours, aucun 500")
    def _():
        for _ in range(8):
            r1 = create_ok(1, "FRANCE", [(1, 1), (2, 1)])
            r2 = create_ok(2, "EUROPE", [(2, 1), (1, 1)])
            i1, i2 = r1.json["id"], r2.json["id"]
            res = parallel([lambda: post(f"/orders/{i1}/confirm"), lambda: post(f"/orders/{i2}/cancel"),
                            lambda: create(3, "FRANCE", [(2, 1), (1, 1)]), lambda: create(3, "FRANCE", [(1, 1), (2, 1)]),
                            lambda: post(f"/orders/{i2}/confirm"), lambda: post(f"/orders/{i1}/cancel")])
            for x in res:
                check(isinstance(x, Resp) and x.status < 500, f"reponse inattendue {x if not isinstance(x, Resp) else x.status}")


# =========================================================================== CTT-17 : expiration des reservations

def run_expiry():
    @case("CTT-17", "CA1/CA3/CA6 job : PENDING echues annulees (RESERVATION_EXPIRED, stock rendu exactement) ; CONFIRMED, CANCELLED, PENDING recente et PENDING a 12 min intactes ; VIP a 15 min aussi")
    def _():
        need_db()
        before = {p: stock(p) for p in (1, 2, 3, 4)}
        m0 = metric("orders_reservations_expired_total") or 0.0
        j1 = create_ok(3, "FRANCE", [(1, 2), (2, 1)]).json  # VIP, two products (hidden rule : 15 min, not 30)
        j2 = create_ok(2, "EUROPE", [(3, 1)]).json
        j3 = create_ok(1, "FRANCE", [(4, 1)]).json  # confirmed
        j4 = create_ok(1, "FRANCE", [(4, 1)]).json  # cancelled by the customer
        j5 = create_ok(1, "FRANCE", [(4, 1)]).json  # young PENDING
        j6 = create_ok(1, "FRANCE", [(4, 1)]).json  # PENDING aged 12 min : not due yet
        eq(post(f"/orders/{j3['id']}/confirm").status, 200, "confirm j3")
        eq(post(f"/orders/{j4['id']}/cancel").status, 200, "cancel j4")
        age([j1["id"], j2["id"]], 16 * 60)
        age([j3["id"], j4["id"]], 16 * 60)
        age([j6["id"]], 12 * 60)
        deadline = time.time() + CFG["job_timeout"]
        while time.time() < deadline:
            if all(get(f"/orders/{o['id']}").json["status"] == "CANCELLED" for o in (j1, j2)):
                break
            time.sleep(3)
        for o in (j1, j2):
            g = get(f"/orders/{o['id']}")
            eq(g.json["status"], "CANCELLED", f"commande {o['id']} annulee par le job (delai {CFG['job_timeout']} s)")
            eq((g.json["cancellationReason"], g.json["reservationExpiresAt"]), ("RESERVATION_EXPIRED", None), "etat")
            eq(g.json["amount"], o["amount"], "montants inchanges")
            eq(g.json["createdAt"] < o["createdAt"], True, "createdAt recule")
        eq({p: stock(p) for p in (1, 2, 3)}, {p: before[p] for p in (1, 2, 3)}, "stock P1-P3 rendu exactement")
        eq(stock(4), before[4] - 3, "stock P4 : j3, j5, j6 gardent leur reservation, j4 a ete rendue")
        g3 = get(f"/orders/{j3['id']}").json
        eq((g3["status"], g3["cancellationReason"]), ("CONFIRMED", None), "CONFIRMED intacte")
        g4 = get(f"/orders/{j4['id']}").json
        eq((g4["status"], g4["cancellationReason"]), ("CANCELLED", "CUSTOMER_REQUEST"), "CANCELLED client intacte")
        eq(get(f"/orders/{j5['id']}").json["status"], "PENDING", "PENDING recente intacte")
        eq(get(f"/orders/{j6['id']}").json["status"], "PENDING", "PENDING a 12 min intacte")
        m1 = metric("orders_reservations_expired_total")
        check(m1 is not None and m1 - m0 >= 2, f"orders_reservations_expired_total {m0} -> {m1}")
        # CA6 : after expiry, confirm -> RESERVATION_EXPIRED, cancel -> INVALID_ORDER_STATUS
        c = post(f"/orders/{j1['id']}/confirm")
        problem(c, 409, "RESERVATION_EXPIRED", orderId=j1["id"])
        check(re.search(r"expired at \d{4}-\d\d-\d\dT[\d:.]+Z", c.json["detail"]), c.json["detail"])
        c = post(f"/orders/{j1['id']}/cancel")
        problem(c, 409, "INVALID_ORDER_STATUS", orderId=j1["id"], currentStatus="CANCELLED")
        eq(c.json["detail"], f"Order {j1['id']} is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.", "detail")
        eq({p: stock(p) for p in (1, 2, 3)}, {p: before[p] for p in (1, 2, 3)}, "stock jamais rendu deux fois")
        for o in (j5, j6):
            cancel_quiet(o["id"])
        cancel_quiet(j3["id"])


# =========================================================================== Actuator / OpenAPI

def run_actuator():
    @case("Actuator", "/actuator/health : 200 UP")
    def _():
        r = get("/actuator/health")
        eq(r.status, 200, "statut")
        eq(r.json["status"], "UP", "status")

    @case("Actuator", "/actuator/info : nom, version et date du build")
    def _():
        b = get("/actuator/info").json["build"]
        check(b.get("version"), "version absente")
        check(b.get("name") and b.get("time"), f"build incomplet {b}")
        print(f"      (version {b['version']}, build {b['time']})")

    @case("Actuator", "/actuator/prometheus : les 3 metriques metier (expirees, duree d'un passage, conflits de version) sans identifiant en etiquette")
    def _():
        r = get("/actuator/prometheus")
        eq(r.status, 200, "statut")
        for m in ("orders_reservations_expired_total", "orders_reservation_expiry_pass_seconds_count",
                  "orders_concurrent_modifications_total"):
            check(re.search(rf"^{m}\b", r.text, re.M), f"metrique {m} absente")
        for line in r.text.splitlines():
            if line.startswith("orders_"):
                check(not re.search(r'(order|customer|product)_?id', line), f"identifiant en etiquette : {line}")

    @case("Actuator", "Actuator : seuls health, info et prometheus sont exposes (env/beans/metrics -> 404)")
    def _():
        for p in ("/actuator/env", "/actuator/beans", "/actuator/metrics"):
            eq(get(p).status, 404, p)

    @case("OpenAPI", "/v3/api-docs : 5 routes, codes de succes et d'erreur documentes")
    def _():
        r = get("/v3/api-docs")
        eq(r.status, 200, "statut")
        d = r.json
        eq(set(d["paths"]), {"/orders", "/orders/{id}", "/orders/{id}/confirm", "/orders/{id}/cancel", "/customers/{id}/orders"}, "routes")
        expected = {("/orders", "post"): {"201", "400", "409", "422"}, ("/orders/{id}", "get"): {"200", "400", "404"},
                    ("/orders/{id}/confirm", "post"): {"200", "400", "404", "409"},
                    ("/orders/{id}/cancel", "post"): {"200", "400", "404", "409"},
                    ("/customers/{id}/orders", "get"): {"200", "400", "404"}}
        for (path, m), codes in expected.items():
            got = set(d["paths"][path][m]["responses"])
            check(codes <= got, f"{m.upper()} {path} : codes {sorted(got)} sans {sorted(codes - got)}")

    @case("OpenAPI", "Swagger UI disponible en profil dev (302 -> 200)")
    def _():
        r = get("/swagger-ui.html")
        check(r.status in (200, 302), f"statut {r.status}")
        if r.status == 302:
            eq(get(r.headers["location"].split(CFG["host"] + ":" + str(CFG["port"]))[-1]).status, 200, "cible")


if __name__ == "__main__":
    sys.exit(main())
