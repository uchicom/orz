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

package com.uchicom.orz.test;

import com.uchicom.orz.Db;
import com.uchicom.orz.IciqlException;
import com.uchicom.orz.LockWait;
import com.uchicom.orz.QueryWhere;
import com.uchicom.orz.test.models.Product;
import com.uchicom.orz.util.IciqlLogger;
import com.uchicom.orz.util.IciqlLogger.IciqlListener;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;

/**
 * Tests of selectForUpdate and selectFirstForUpdate.
 * <p>
 * The locking tests run on the current test database if it supports row locking,
 * otherwise on an in-memory H2 database.
 */
public class ForUpdateTest {

    private static final String H2_URL = "jdbc:h2:mem:forupdate";

    private Db db;

    private boolean useH2;

    @Before
    public void setUp() throws SQLException {
        db = IciqlSuite.openNewDb();
        useH2 = !isSupported(db);
        if (useH2) {
            db.close();
            db = openH2();
        }
        db.insertAll(Product.getList());
        db.setAutoSavePoint(false);
        db.getConnection().setAutoCommit(false);
    }

    @After
    public void tearDown() throws SQLException {
        db.getConnection().rollback();
        db.getConnection().setAutoCommit(true);
        db.setAutoSavePoint(true);
        db.close();
    }

    @Test
    public void testSelectForUpdate() {
        Product p = new Product();
        List<Product> list = db.from(p).where(p.category).is("Condiments").selectForUpdate(LockWait.WAIT);
        assertEquals(5, list.size());
        assertEquals(10, db.from(p).selectForUpdate(LockWait.WAIT).size());

        List<String> names = db.from(p).where(p.productId).is(1).selectForUpdate(LockWait.WAIT, p.productName);
        assertEquals("[Chai]", names.toString());
        names = db.from(p).selectForUpdate(LockWait.WAIT, p.productName);
        assertEquals(10, names.size());
    }

    @Test
    public void testSelectFirstForUpdate() {
        Product p = new Product();
        Product first = db.from(p).where(p.productId).is(1).selectFirstForUpdate(LockWait.WAIT);
        assertEquals("Chai", first.productName);
        String name = db.from(p).where(p.productId).is(2).selectFirstForUpdate(LockWait.WAIT, p.productName);
        assertEquals("Chang", name);

        assertNull(db.from(p).where(p.productId).is(99).selectFirstForUpdate(LockWait.WAIT));
        assertNull(db.from(p).where(p.productId).is(99).selectFirstForUpdate(LockWait.WAIT, p.productName));

        // more than one row matches
        assertEquals(1, db.from(p).limit(1).selectForUpdate(LockWait.WAIT).size());
        db.from(p).selectFirstForUpdate(LockWait.WAIT);
        db.from(p).where(p.category).is("Condiments").selectFirstForUpdate(LockWait.WAIT, p.productName);
    }

    @Test
    public void testSelectFirstKeepsLimit() {
        Product p = new Product();
        QueryWhere<Product> where = db.from(p).where(p.category).is("Condiments");
        where.selectFirst();
        assertTrue(where.getSQL(), isLimitedToOneRow(where.getSQL()));
        assertEquals(1, where.select().size());

        // specify the limit again to change it
        assertEquals(3, where.limit(3).select().size());
        where.selectFirst(p.productName);
        assertEquals(1, where.select().size());
        assertEquals(5, where.limit(0).select().size());

        where.selectFirstForUpdate(LockWait.WAIT);
        assertEquals(1, where.select().size());
        where.limit(0).selectFirstForUpdate(LockWait.WAIT, p.productName);
        assertEquals(1, where.select().size());
    }

    private static boolean isLimitedToOneRow(String sql) {
        return sql.endsWith(" LIMIT 1") || sql.endsWith(" FETCH NEXT 1 ROW ONLY");
    }

    @Test
    public void testSelectFirstLimitsRows() throws InterruptedException {
        // listeners are called on another thread
        final BlockingQueue<String> statements = new LinkedBlockingQueue<String>();
        IciqlListener listener = (type, statement) -> statements.add(statement);
        Product p = new Product();
        QueryWhere<Product> where = db.from(p).where(p.category).is("Condiments");
        IciqlLogger.registerListener(listener);
        try {
            where.selectFirst();
            where.selectFirst(p.productName);
        } finally {
            IciqlLogger.unregisterListener(listener);
        }
        for (int i = 0; i < 2; i++) {
            String statement = statements.poll(10, TimeUnit.SECONDS);
            assertNotNull("the statement is not logged", statement);
            assertTrue(statement, isLimitedToOneRow(statement));
        }
    }

    @Test
    public void testUnsupportedLockWait() throws SQLException {
        assumeTrue(IciqlSuite.isH2(db) || IciqlSuite.isDerby(db));
        assumeFalse(hasLockOptions(db));
        Product p = new Product();
        for (LockWait lockWait : new LockWait[]{LockWait.NOWAIT, LockWait.SKIP_LOCKED, null}) {
            try {
                db.from(p).selectForUpdate(lockWait);
                fail(String.valueOf(lockWait));
            } catch (IciqlException e) {
                // expected
            }
            try {
                db.from(p).where(p.productId).is(1).selectFirstForUpdate(lockWait, p.productName);
                fail(String.valueOf(lockWait));
            } catch (IciqlException e) {
                // expected
            }
        }
    }

    @Test
    public void testNoWaitAndSkipLocked() throws SQLException {
        assumeTrue(hasLockOptions(db));
        final Db other = useH2 ? openH2() : IciqlSuite.openCurrentDb();
        try {
            Product p2 = new Product();
            other.from(p2);
            other.setAutoSavePoint(false);
            other.getConnection().setAutoCommit(false);

            Product p = new Product();
            db.from(p).where(p.productId).is(1).selectFirstForUpdate(LockWait.WAIT);

            try {
                other.from(p2).where(p2.productId).is(1).selectForUpdate(LockWait.NOWAIT);
                fail("the locked row was selected");
            } catch (IciqlException e) {
                // the row is locked
            }
            other.getConnection().rollback();

            List<Product> list = other.from(p2).selectForUpdate(LockWait.SKIP_LOCKED);
            assertEquals(9, list.size());
            for (Product product : list) {
                assertTrue(product.toString(), product.productId != 1);
            }
            other.getConnection().rollback();
        } finally {
            other.getConnection().setAutoCommit(true);
            other.close();
        }
    }

    @Test
    public void testAutoCommit() throws SQLException {
        db.getConnection().setAutoCommit(true);
        Product p = new Product();
        try {
            db.from(p).selectForUpdate(LockWait.WAIT);
            fail();
        } catch (IciqlException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("auto-commit"));
        } finally {
            db.getConnection().setAutoCommit(false);
        }
    }

    @Test
    public void testRowIsLockedUntilTransactionEnds() throws Exception {
        final Db other = useH2 ? openH2() : IciqlSuite.openCurrentDb();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            final Product p2 = new Product();
            other.from(p2);

            Product p = new Product();
            db.from(p).where(p.productId).is(1).selectFirstForUpdate(LockWait.WAIT);

            Future<Integer> update = executor.submit(() -> other.from(p2).set(p2.unitsInStock).to(0)
                    .where(p2.productId).is(1).update());
            try {
                update.get(500, TimeUnit.MILLISECONDS);
                fail("the row is not locked");
            } catch (TimeoutException e) {
                // waiting for the lock
            }

            db.getConnection().commit();
            assertEquals(1, update.get(10, TimeUnit.SECONDS).intValue());
        } finally {
            executor.shutdown();
            executor.awaitTermination(10, TimeUnit.SECONDS);
            other.close();
        }
    }

    @Test
    public void testUnsupportedDialect() {
        Db current = IciqlSuite.openNewDb();
        try {
            assumeFalse(isSupported(current));
            Product p = new Product();
            try {
                current.from(p).selectForUpdate(LockWait.WAIT);
                fail();
            } catch (IciqlException e) {
                // expected
            }
            try {
                current.from(p).selectFirstForUpdate(LockWait.WAIT);
                fail();
            } catch (IciqlException e) {
                // expected
            }
        } finally {
            current.close();
        }
    }

    private static boolean hasLockOptions(Db db) throws SQLException {
        if (IciqlSuite.isH2(db)) {
            DatabaseMetaData data = db.getConnection().getMetaData();
            int major = data.getDatabaseMajorVersion();
            return major > 2 || (major == 2 && data.getDatabaseMinorVersion() >= 2);
        }
        return isSupported(db) && !IciqlSuite.isDerby(db);
    }

    private static Db openH2() {
        return Db.open(H2_URL, "sa", "sa");
    }

    private static boolean isSupported(Db db) {
        return IciqlSuite.isH2(db) || IciqlSuite.isDerby(db) || IciqlSuite.isMySQL(db)
                || db.getDialect().getClass().getSimpleName().equals("SQLDialectPostgreSQL");
    }
}
