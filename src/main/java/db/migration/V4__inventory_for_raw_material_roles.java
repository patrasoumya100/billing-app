package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Raw material stock moved out of the Raw Material screen into Inventory: roles that had the one get both.
 * On a new database there are no roles yet.
 */
public class V4__inventory_for_raw_material_roles extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        try (Statement statement = context.getConnection().createStatement()) {
            try (ResultSet found = statement.executeQuery("SELECT COUNT(*) FROM information_schema.tables "
                    + "WHERE table_name = 'APP_ROLE_SCREEN'")) {
                found.next();
                if (found.getInt(1) == 0) {
                    return;
                }
            }
            statement.execute("INSERT INTO app_role_screen (role_id, screen) "
                    + "SELECT role_id, 'INVENTORY' FROM app_role_screen WHERE screen = 'PRODUCTION'");
        }
    }
}
