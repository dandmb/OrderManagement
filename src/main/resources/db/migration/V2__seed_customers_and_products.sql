-- Reference data: one customer per status, a small catalog with varied prices, weights and stocks.
INSERT INTO customer (id, name, status)
VALUES (1, 'Alice Standard', 'STANDARD'),
       (2, 'Bob Premium', 'PREMIUM'),
       (3, 'Victor Vip', 'VIP');

INSERT INTO product (id, name, unit_price, unit_weight_kg, stock_quantity)
VALUES (1, 'Car air freshener', 4.99, 0.050, 500),
       (2, 'Car safety kit', 24.50, 0.800, 200),
       (3, 'Rubber floor mats', 49.90, 1.200, 100),
       (4, 'Type 2 charging cable', 189.90, 2.500, 50),
       (5, 'Towbar bike rack', 349.00, 13.500, 2); -- low stock on purpose

-- Explicit ids above: move identity sequences past them for future inserts.
SELECT setval(pg_get_serial_sequence('customer', 'id'), (SELECT max(id) FROM customer));
SELECT setval(pg_get_serial_sequence('product', 'id'), (SELECT max(id) FROM product));
