/*
 * Copyright 2026 uchicom.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.uchicom.orz;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * Tests of the row locking clause of each dialect.
 */
public class ForUpdateDialectTest {

    @Test
    public void testWait() {
        assertEquals(" FOR UPDATE", forUpdate(new SQLDialectH2(), LockWait.WAIT));
        assertEquals(" FOR UPDATE", forUpdate(new SQLDialectMySQL(), LockWait.WAIT));
        assertEquals(" FOR UPDATE", forUpdate(new SQLDialectPostgreSQL(), LockWait.WAIT));
        assertEquals(" FOR UPDATE WITH RS", forUpdate(new SQLDialectDerby(), LockWait.WAIT));
    }

    @Test
    public void testNoWaitAndSkipLocked() {
        for (SQLDialect dialect : new SQLDialect[]{new SQLDialectMySQL(), new SQLDialectPostgreSQL()}) {
            assertEquals(" FOR UPDATE NOWAIT", forUpdate(dialect, LockWait.NOWAIT));
            assertEquals(" FOR UPDATE SKIP LOCKED", forUpdate(dialect, LockWait.SKIP_LOCKED));
        }
    }

    @Test
    public void testH2Version() {
        for (int[] version : new int[][]{{2, 2}, {2, 5}, {3, 0}}) {
            SQLDialect dialect = h2(version[0], version[1]);
            assertEquals(" FOR UPDATE NOWAIT", forUpdate(dialect, LockWait.NOWAIT));
            assertEquals(" FOR UPDATE SKIP LOCKED", forUpdate(dialect, LockWait.SKIP_LOCKED));
        }
        for (int[] version : new int[][]{{1, 4}, {2, 1}}) {
            SQLDialect dialect = h2(version[0], version[1]);
            assertEquals(" FOR UPDATE", forUpdate(dialect, LockWait.WAIT));
            assertUnsupported(dialect, LockWait.NOWAIT);
            assertUnsupported(dialect, LockWait.SKIP_LOCKED);
        }
    }

    private SQLDialect h2(int major, int minor) {
        SQLDialectH2 dialect = new SQLDialectH2();
        dialect.databaseMajorVersion = major;
        dialect.databaseMinorVersion = minor;
        return dialect;
    }

    @Test
    public void testUnsupported() {
        for (LockWait lockWait : LockWait.values()) {
            assertUnsupported(new SQLDialectDefault(), lockWait);
            assertUnsupported(new SQLDialectHSQL(), lockWait);
            assertUnsupported(new SQLDialectMSSQL(), lockWait);
            assertUnsupported(new SQLDialectSQLite(), lockWait);
        }
        for (LockWait lockWait : new LockWait[]{LockWait.NOWAIT, LockWait.SKIP_LOCKED}) {
            assertUnsupported(new SQLDialectH2(), lockWait);
            assertUnsupported(new SQLDialectDerby(), lockWait);
        }
    }

    private void assertUnsupported(SQLDialect dialect, LockWait lockWait) {
        try {
            forUpdate(dialect, lockWait);
            fail(dialect.getClass().getSimpleName() + " " + lockWait);
        } catch (IciqlException e) {
            // expected
        }
    }

    private String forUpdate(SQLDialect dialect, LockWait lockWait) {
        SQLStatement stat = new SQLStatement(null);
        stat.appendSQL("");
        dialect.appendForUpdate(stat, lockWait);
        return stat.getSQL();
    }
}
