/*
 * Copyright 2011 James Moger.
 * Copyright 2026 uchicom.
 * Modified by uchicom: package renamed from com.iciql to com.uchicom.orz.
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
import com.uchicom.orz.NestedConditions;
import com.uchicom.orz.Iciql.IQColumn;
import com.uchicom.orz.Iciql.IQTable;
import com.uchicom.orz.Query;
import com.uchicom.orz.QueryJoinChain;
import com.uchicom.orz.QueryWhere;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Tests of Joins.
 */
public class JoinTest {

    Db db;

    @Before
    public void setup() {
        db = IciqlSuite.openNewDb();

        db.insertAll(UserId.getList());
        db.insertAll(UserNote.getList());
    }

    @After
    public void tearDown() {
        db.close();
    }

    @Test
    public void testPrimitiveJoin() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        List<UserNote> notes = db.from(u).innerJoin(n).on(u.id).is(n.userId).where(u.id).is(2)
                .select(new UserNote() {
                    {
                        userId = n.userId;
                        id = n.id;
                        text = n.text;
                    }
                });
        assertEquals(3, notes.size());
    }

    @Test
    public void testPrimitiveJoinAndSimpleSelect() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        List<UserId> userIds = db.from(u).innerJoin(n).on(u.id).is(n.userId).where(n.text).is("D")
                .select();
        assertEquals(1, userIds.size());
        assertEquals(1, userIds.get(0).id);
    }

    @Test
    public void testJoin() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        // this query returns 1 UserId if the user has a note
        // it's purpose is to confirm fluency/type-safety on a very simple
        // join case where the main table is filtered/reduced by hits in a
        // related table

        List<UserId> users = db.from(u).innerJoin(n).on(u.id).is(n.userId).where(u.id).is(2).selectDistinct();

        assertEquals(1, users.size());
        assertEquals(2, users.get(0).id);
    }

    @Test
    public void testLeftJoin() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        List<UserId> notes = db.from(u).leftJoin(n).on(u.id).is(n.userId).where(u.id).is(4).select();
        assertEquals(1, notes.size());
        assertEquals(4, notes.get(0).id);
    }

    @Test
    public void testCompoundJoin() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        QueryWhere<UserId> q = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(u.name).is("Dick")
                .where(u.id).is(2).or(u.id).is(1);

        List<UserId> users = q.selectDistinct();
        assertEquals(1, users.size());
        assertEquals(2, users.get(0).id);
        assertTrue(q.toSQL().contains("AND"));
    }

    @Test
    public void testSelectFirstToSQLAcrossInstances() {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        // selectFirst on the chain, SQL from the original query
        Query<UserId> query = db.from(u);
        query.innerJoin(n).on(u.id).is(n.userId).where(u.id).is(1).selectFirst();
        assertLimitedToOneRow(query.toSQL());
        assertLimitedToOneRow(query.getSQL());

        // selectFirst on the original query, SQL from the chain
        query = db.from(u);
        QueryJoinChain<UserId> chain = query.innerJoin(n).on(u.id).is(n.userId);
        query.selectFirst();
        assertLimitedToOneRow(chain.toSQL());
        assertLimitedToOneRow(chain.getSQL());
    }

    @Test
    public void testOffsetAcrossInstances() {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        Query<UserId> query = db.from(u);
        QueryJoinChain<UserId> chain = query.innerJoin(n).on(u.id).is(n.userId);
        chain.limit(2).offset(1);
        assertEquals(query.toSQL(), chain.toSQL());
        assertEquals(2, query.select().size());
    }

    @Test
    public void testConditionDepthAcrossInstances() {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        // open on the chain, close through the original query
        Query<UserId> query = db.from(u);
        QueryWhere<UserId> where = query.innerJoin(n).on(u.id).is(n.userId)
                .where(u.id).is(1).andOpen();
        query.where(u.id).is(1).close();
        assertEquals(3, where.select().size());
    }

    private void assertLimitedToOneRow(String sql) {
        // Derby uses FETCH NEXT instead of LIMIT
        assertTrue(sql, sql.endsWith(" LIMIT 1") || sql.endsWith(" FETCH NEXT 1 ROW ONLY"));
    }

    @Test
    public void testJoinAndChain() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        QueryWhere<UserId> q = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).noneOf("A", "D", "G")
                .where(u.id).exceeds(0);
        List<UserId> users = q.selectDistinct();
        assertEquals(2, users.size());
        String sql = q.toSQL();
        assertTrue(sql, sql.contains("NOT IN"));
        assertTrue(sql, sql.matches("(?s).* ON .* AND .*NOT IN.*"));

        // chain further conditions, then keep using the query
        List<UserId> users2 = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).isNot("A")
                .and(u.name).is("Dick")
                .where(u.id).exceeds(0).selectDistinct();
        assertEquals(1, users2.size());
        assertEquals(2, users2.get(0).id);
    }

    @Test
    public void testJoinOneOf() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        // only user 1 has notes A, D, G
        QueryWhere<UserId> q = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).oneOf("A", "D", "G")
                .where(u.id).exceeds(0);
        List<UserId> users = q.selectDistinct();
        assertEquals(1, users.size());
        assertEquals(1, users.get(0).id);
        assertTrue(q.toSQL().contains("IN('A', 'D', 'G')"));

        // Iterable and chained variants
        List<UserId> users2 = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).oneOf(Arrays.asList("A", "B", "D", "E"))
                .and(n.text).oneOf(Arrays.asList("A", "D"))
                .where(u.id).exceeds(0).selectDistinct();
        assertEquals(1, users2.size());
        assertEquals(1, users2.get(0).id);
    }

    @Test
    public void testJoinIsNullIsNotNull() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        // no note text is null: nothing joins
        QueryWhere<UserId> q = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).isNull()
                .where(u.id).exceeds(0);
        assertEquals(0, q.selectDistinct().size());
        assertTrue(q.toSQL().contains("IS NULL"));

        // all note texts are not null: all users join
        QueryWhere<UserId> q2 = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).isNotNull()
                .where(u.id).exceeds(0);
        assertEquals(3, q2.selectDistinct().size());
        assertTrue(q2.toSQL().contains("IS NOT NULL"));

        // chained variants
        List<UserId> users3 = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).isNotNull()
                .and(n.text).isNull()
                .where(u.id).exceeds(0).selectDistinct();
        assertEquals(0, users3.size());

        List<UserId> users4 = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).isNull()
                .and(n.text).isNotNull()
                .where(u.id).exceeds(0).selectDistinct();
        assertEquals(0, users4.size());
    }

    @Test
    public void testJoinIsNot() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        QueryWhere<UserId> q = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).isNot("A")
                .where(u.id).exceeds(0);
        assertTrue(q.toSQL().contains("<>"));
        assertEquals(3, q.selectDistinct().size());

        // chained variant: user 1 only has A, D, G so it disappears
        List<UserId> users = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).isNot("A")
                .and(n.text).isNot("D")
                .and(n.text).isNot("G")
                .where(u.id).exceeds(0).selectDistinct();
        assertEquals(2, users.size());

        // primitive variant
        List<UserId> users2 = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(u.id).isNot(1)
                .where(u.id).exceeds(0).selectDistinct();
        assertEquals(2, users2.size());
    }

    @Test
    public void testJoinNoneOf() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        // user 1 only has notes A, D, G so it must not be joined
        QueryWhere<UserId> q = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).noneOf("A", "D", "G")
                .where(u.id).exceeds(0);
        List<UserId> users = q.selectDistinct();
        assertEquals(2, users.size());
        assertTrue(q.toSQL().contains("NOT IN"));

        // Iterable and chained variants
        List<UserId> users2 = db.from(u)
                .innerJoin(n)
                .on(u.id).is(n.userId)
                .and(n.text).noneOf(Arrays.asList("A", "D", "G"))
                .and(n.text).noneOf(Arrays.asList("B", "E", "H"))
                .where(u.id).exceeds(0).selectDistinct();
        assertEquals(1, users2.size());
        assertEquals(3, users2.get(0).id);
    }

    @Test
    public void testSubQuery() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        QueryWhere<UserId> q = db.from(u).where(u.id).in(db.from(n).where(n.userId).exceeds(0).subQuery(n.userId));
        List<UserId> notes = q.select();
        assertEquals(3, notes.size());

        // do not test MySQL on this statement because the databases
        if (IciqlSuite.isMySQL(db)) {
            assertEquals("SELECT * FROM UserId WHERE `id` in (SELECT `userId` FROM UserNote WHERE `userId` > 0 )", q.toSQL());
        } else {
            assertEquals("SELECT * FROM UserId WHERE id in (SELECT userId FROM UserNote WHERE userId > 0 )", q.toSQL());
        }
    }

    @Test
    public void testSubQueryNotInExists() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();

        List<UserId> none = db.from(u).where(u.id).notIn(db.from(n).where(n.userId).exceeds(0).subQuery(n.userId)).select();
        assertEquals(1, none.size());
        assertEquals(4, none.get(0).id);

        List<UserId> ex = db.from(u).whereExists(db.from(n).where(n.userId).exceeds(0).subQuery(n.userId)).select();
        assertEquals(4, ex.size());

        List<UserId> notEx = db.from(u).whereNotExists(db.from(n).where(n.userId).exceeds(0).subQuery(n.userId)).select();
        assertEquals(0, notEx.size());

        List<UserId> mixed = db.from(u).where(u.id).exceeds(0)
                .andNotExists(db.from(n).where(n.userId).exceeds(1000).subQuery(n.userId)).select();
        assertEquals(4, mixed.size());

        List<UserId> orEx = db.from(u).where(u.id).is(1)
                .orNotExists(db.from(n).where(n.userId).exceeds(0).subQuery(n.userId)).select();
        assertEquals(1, orEx.size());

        // nested conditions (String field, primitives are not supported in nested conditions)
        final Db database = db;
        final UserNote m = new UserNote();
        final UserId u2 = new UserId();
        List<UserNote> nestedAnd = db.from(m).where(new NestedConditions.And<UserNote>(database, m) {{
            and(m.text).is("D");
            andExists(database.from(u2).where(u2.id).exceeds(0).subQuery(u2.id));
        }}).select();
        assertEquals(1, nestedAnd.size());

        List<UserNote> nestedOr = db.from(m).where(new NestedConditions.Or<UserNote>(database, m) {{
            or(m.text).is("D");
            orNotExists(database.from(u2).where(u2.id).exceeds(0).subQuery(u2.id));
        }}).select();
        assertEquals(1, nestedOr.size());
    }

    @Test
    public void testSecondAndThirdTableSameClass() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();
        final UserNote m = new UserNote();
        final UserId u2 = new UserId();

        Query<UserId> q0 = db.from(u);
        QueryWhere<UserId> last = q0
                .innerJoin(n).on(n.userId).is(u.id)
                .leftJoin(m).on(m.userId).is(u.id).and(m.text).noneOf(Arrays.asList("A", "B"))
                .leftJoin(u2).on(u2.id).is(u.id)
                .where(n.text).is("D")
                .and(m.text).isNotNull()
                .and(u2.name).isNotNull();
        String expected = last.toSQL();
        assertTrue(expected, !expected.matches("(?s).*(ON|AND) \\d+ .*"));
        assertEquals(expected, q0.toSQL());
    }

    @Test
    public void testToSQLOnOriginalQuery() throws Exception {
        final UserId u = new UserId();
        final UserNote n = new UserNote();
        final UserNote m = new UserNote();

        Query<UserId> q0 = db.from(u);
        QueryWhere<UserId> last = q0
                .innerJoin(n).on(n.userId).is(u.id)
                .leftJoin(m).on(m.userId).is(u.id).and(m.text).noneOf(Arrays.asList("A", "B"))
                .where(n.text).oneOf(Arrays.asList("C", "D"))
                .and(m.id).isNull();
        String expected = last.toSQL();
        assertTrue(expected, !expected.matches("(?s).*(ON|AND) \\d+ .*"));
        assertEquals(expected, q0.toSQL());
    }

    @IQTable
    public static class UserId {

        @IQColumn(primaryKey = true)
        public int id;

        @IQColumn(length = 10)
        public String name;

        public UserId() {
            // public constructor
        }

        public UserId(int id, String name) {
            this.id = id;
            this.name = name;
        }

        public String toString() {
            return name + " (" + id + ")";
        }

        public static List<UserId> getList() {
            UserId[] list = {new UserId(1, "Tom"), new UserId(2, "Dick"), new UserId(3, "Harry"), new UserId(4, "Jack")};
            return Arrays.asList(list);
        }
    }

    @IQTable
    public static class UserNote {

        @IQColumn(autoIncrement = true, primaryKey = true)
        public int id;

        @IQColumn
        public int userId;

        @IQColumn(length = 10)
        public String text;

        public UserNote() {
            // public constructor
        }

        public UserNote(int userId, String text) {
            this.userId = userId;
            this.text = text;
        }

        public String toString() {
            return text;
        }

        public static List<UserNote> getList() {
            UserNote[] list = {new UserNote(1, "A"), new UserNote(2, "B"), new UserNote(3, "C"),
                    new UserNote(1, "D"), new UserNote(2, "E"), new UserNote(3, "F"), new UserNote(1, "G"),
                    new UserNote(2, "H"), new UserNote(3, "I"),};
            return Arrays.asList(list);
        }
    }
}
