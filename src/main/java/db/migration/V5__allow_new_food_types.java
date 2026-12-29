package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * A database that got the food type when it had only veg, non-veg and egg accepts only those. Makes the column
 * plain text; a database without the column has nothing to change.
 */
public class V5__allow_new_food_types extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        try (Statement statement = context.getConnection().createStatement()) {
            for (String table : List.of("SNACK_ITEM", "CAFE_MENU_ITEM")) {
                try (ResultSet found = statement.executeQuery("SELECT 1 FROM information_schema.columns WHERE table_name = '"
                        + table + "' AND column_name = 'FOOD_TYPE'")) {
                    if (!found.next()) {
                        continue;
                    }
                }
                List<String> checks = new ArrayList<>();
                try (ResultSet found = statement.executeQuery("SELECT constraint_name FROM information_schema.table_constraints "
                        + "WHERE table_name = '" + table + "' AND constraint_type = 'CHECK'")) {
                    while (found.next()) {
                        checks.add(found.getString(1));
                    }
                }
                for (String check : checks) {
                    statement.execute("ALTER TABLE " + table + " DROP CONSTRAINT \"" + check + "\"");
                }
                statement.execute("ALTER TABLE " + table + " ALTER COLUMN food_type SET DATA TYPE VARCHAR(10)");
            }
        }
    }
}
