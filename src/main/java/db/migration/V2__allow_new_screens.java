package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Older databases only accept the screen names that existed when app_role_screen was created.
 * Removes that check; on a new database there is nothing to remove.
 */
public class V2__allow_new_screens extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        try (Statement statement = context.getConnection().createStatement()) {
            List<String> checks = new ArrayList<>();
            try (ResultSet found = statement.executeQuery("SELECT constraint_name FROM information_schema.table_constraints "
                    + "WHERE table_name = 'APP_ROLE_SCREEN' AND constraint_type = 'CHECK'")) {
                while (found.next()) {
                    checks.add(found.getString(1));
                }
            }
            for (String check : checks) {
                statement.execute("ALTER TABLE app_role_screen DROP CONSTRAINT \"" + check + "\"");
            }
        }
    }
}
