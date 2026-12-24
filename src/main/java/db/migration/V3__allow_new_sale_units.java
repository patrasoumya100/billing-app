package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * A database made when snacks had fewer ways of selling only accepts those. Removes that check; on a new
 * database there is nothing to remove.
 */
public class V3__allow_new_sale_units extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        try (Statement statement = context.getConnection().createStatement()) {
            List<String[]> checks = new ArrayList<>();
            try (ResultSet found = statement.executeQuery("SELECT table_name, constraint_name FROM information_schema.table_constraints "
                    + "WHERE table_name IN ('SNACK_ITEM', 'SNACK_BILL_ITEM') AND constraint_type = 'CHECK'")) {
                while (found.next()) {
                    checks.add(new String[]{found.getString(1), found.getString(2)});
                }
            }
            for (String[] check : checks) {
                statement.execute("ALTER TABLE " + check[0] + " DROP CONSTRAINT \"" + check[1] + "\"");
            }
        }
    }
}
