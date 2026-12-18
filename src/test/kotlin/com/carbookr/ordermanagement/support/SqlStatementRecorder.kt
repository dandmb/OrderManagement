package com.carbookr.ordermanagement.support

import org.hibernate.resource.jdbc.spi.StatementInspector
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Records every SQL statement prepared by Hibernate, to count them and read their text (no N+1, LIMIT in SQL).
 * Enabled per test class with `spring.jpa.properties.hibernate.session_factory.statement_inspector`.
 * Assumption: the statements of every thread are recorded, which holds as long as no background job runs during
 * the test: the reservation expiry job (CTT-17) is disabled in tests (`src/test/resources/config/application.yaml`).
 */
class SqlStatementRecorder : StatementInspector {

    override fun inspect(sql: String): String {
        statements += sql
        return sql
    }

    companion object {
        private val statements = CopyOnWriteArrayList<String>()

        fun clear() = statements.clear()

        fun recorded(): List<String> = statements.toList()
    }
}
