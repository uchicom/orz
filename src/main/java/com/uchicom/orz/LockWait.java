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

/**
 * What a select for update does with rows locked by another transaction.
 */
public enum LockWait {

    /**
     * Waits until the lock is released, up to the lock timeout of the database.
     * Supported by H2, Derby, MySQL and PostgreSQL.
     */
    WAIT,

    /**
     * Fails at once. Supported by H2 2.2 or later, MySQL 8 or later and
     * PostgreSQL.
     */
    NOWAIT,

    /**
     * Leaves the locked rows out of the result. Supported by H2 2.2 or later, MySQL
     * 8 or later and PostgreSQL 9.5 or later.
     */
    SKIP_LOCKED
}
