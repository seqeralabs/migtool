package io.seqera.migtool;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;

import io.seqera.migtool.template.SqlTemplate;
import org.junit.Test;

/**
 * Runs the {@code migtool-min} jar with no Groovy on the classpath: SQL migrations work, an
 * already-applied Groovy migration is accepted, and a pending one fails with a clear error.
 *
 * @author Paolo Di Tommaso
 */
public class MigToolMinTest {

    private static MigTool tool(String url, String location) {
        return new MigTool()
                .withDriver("org.h2.Driver")
                .withDialect("h2")
                .withUrl(url)
                .withUser("sa")
                .withPassword("")
                .withLocations("classpath:" + location);
    }

    private static int countOrganizations(String url) throws Exception {
        try (Connection conn = DriverManager.getConnection(url, "sa", "");
             Statement stm = conn.createStatement();
             ResultSet rs = stm.executeQuery("select count(*) from organization")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    @Test
    public void classpathHasNoGroovy() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("groovy.lang.GroovyShell"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("io.seqera.migtool.GroovyMigrationRunner"));
        assertFalse(MigTool.isGroovySupported(MigTool.class.getClassLoader()));
    }

    @Test
    public void runsSqlMigrationsWithoutGroovy() throws Exception {
        final String url = "jdbc:h2:mem:min_sql;DB_CLOSE_DELAY=-1";
        tool(url, "min-sql").run();
        assertEquals(1, countOrganizations(url));
    }

    @Test
    public void acceptsAnAlreadyAppliedGroovyMigration() throws Exception {
        final String url = "jdbc:h2:mem:min_applied;DB_CLOSE_DELAY=-1";
        // V01 applied by a first run: creates MIGTOOL_HISTORY and the table
        tool(url, "min-sql-v01").run();
        // record V02 (Groovy) as applied, as a database migrated by `migtool` would have it
        final MigRecord groovy = MigRecord.parseResourcePath("min-groovy/V02__insert_organization.groovy", MigRecord.DEFAULT_PATTERN);
        try (Connection conn = DriverManager.getConnection(url, "sa", "");
             PreparedStatement insert = conn.prepareStatement(SqlTemplate.defaultTemplate().insetMigration(MigTool.MIGTOOL_TABLE))) {
            insert.setInt(1, groovy.rank);
            insert.setString(2, groovy.script);
            insert.setString(3, groovy.checksum);
            insert.setTimestamp(4, new Timestamp(System.currentTimeMillis()));
            insert.setInt(5, 1);
            insert.executeUpdate();
        }

        // the Groovy migration is only checksum-verified: no Groovy needed
        tool(url, "min-groovy").run();
        assertEquals(0, countOrganizations(url));
    }

    @Test
    public void failsClearlyOnAPendingGroovyMigration() throws Exception {
        final String url = "jdbc:h2:mem:min_groovy;DB_CLOSE_DELAY=-1";
        final IllegalStateException e = assertThrows(IllegalStateException.class, () -> tool(url, "min-groovy").run());
        assertTrue(e.getMessage(), e.getMessage().contains("V02__insert_organization.groovy"));
        assertTrue(e.getMessage(), e.getMessage().contains("'io.seqera:migtool'"));
        assertFalse(e.getMessage(), e.getMessage().contains("RECOVER THE DATABASE"));
        // V01 (SQL) was applied before the Groovy one was reached
        assertEquals(0, countOrganizations(url));
    }
}
