package io.seqera.migtool;

import java.sql.Connection;
import java.util.Map;

import groovy.lang.Binding;
import groovy.lang.Closure;
import groovy.lang.GroovyShell;
import groovy.sql.Sql;

/**
 * Runs a Groovy migration script. This is the only class that uses Groovy: {@link MigTool} calls
 * it with JDK types only, so MigTool loads without Groovy on the classpath. The {@code migtool-min}
 * artifact ships without this class and without the Groovy dependencies.
 *
 * @author Paolo Di Tommaso
 */
final class GroovyMigrationRunner {

    private GroovyMigrationRunner() {}

    /**
     * Evaluate a Groovy migration script in a transaction, binding a {@code sql}
     * ({@link groovy.sql.Sql}) variable to the given connection.
     *
     * @param conn the connection the script runs on
     * @param script the Groovy script source
     */
    static void run(Connection conn, String script) throws Exception {
        // Bind a `sql` variable, so it can be handled in scripts
        final Sql sql = new Sql(conn);
        final Binding binding = new Binding( Map.of("sql", sql) );
        final GroovyShell shell = new GroovyShell(binding);

        // Run the script in a transaction in order to prevent inconsistent final states
        final Closure<Object> closure = new Closure<Object>(null) {
            public Object doCall() {
                return shell.evaluate(script);
            }
        };
        sql.withTransaction(closure);
    }
}
