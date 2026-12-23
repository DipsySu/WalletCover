package io.github.dipsysu.walletcover;

import java.util.ArrayList;
import java.util.List;

/** Prints a plan for tests/sql_test.py. Arguments: entrance flag, then name and URI pairs. */
final class DumpPlan {
    public static void main(String[] args) {
        List<String[]> covers = new ArrayList<>();
        for (int i = 1; i + 1 < args.length; i += 2) covers.add(new String[]{args[i], args[i + 1]});
        for (CoverSql.Step step : CoverSql.plan(covers, args[0].equals("1"))) {
            // One step per record: the SQL, then its arguments, separated by unit separators.
            StringBuilder line = new StringBuilder(step.sql);
            for (Object arg : step.args) line.append('\u001f').append(arg);
            System.out.print(line.append('\u001e'));
        }
    }
}
