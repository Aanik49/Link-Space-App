package com.linkspace.app.revisit

import com.linkspace.app.domain.sync.ConflictPolicy
import com.linkspace.app.domain.sync.ConflictPolicy.Incoming
import com.linkspace.app.domain.sync.ConflictPolicy.Write
import com.linkspace.app.domain.sync.VersionInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class ConflictPolicyTest {
    private fun v(at: Long, deleted: Boolean = false) = VersionInfo(at, deleted)

    @Test fun write_newRecordAndOlderOrEqualRemoteAreAllowed() {
        assertEquals(Write.ALLOW, ConflictPolicy.checkWrite(null, v(5)))
        assertEquals(Write.ALLOW, ConflictPolicy.checkWrite(v(4), v(5)))
        assertEquals(Write.ALLOW, ConflictPolicy.checkWrite(v(5), v(5)))
    }

    @Test fun write_newerRemoteIsNeverOverwritten() =
        assertEquals(Write.REJECT_REMOTE_NEWER, ConflictPolicy.checkWrite(v(9), v(5)))

    @Test fun write_deletedRemoteBeatsAnyEdit() {
        assertEquals(Write.REJECT_TOMBSTONED, ConflictPolicy.checkWrite(v(1, deleted = true), v(999)))
    }

    @Test fun write_aDeletionAlwaysGoesThrough() {
        assertEquals(Write.ALLOW, ConflictPolicy.checkWrite(v(100), v(1, deleted = true)))
        assertEquals(Write.ALLOW, ConflictPolicy.checkWrite(v(1, deleted = true), v(2, deleted = true)))
    }

    @Test fun incoming_insertReplaceKeepIgnore() {
        assertEquals(Incoming.INSERT, ConflictPolicy.incoming(null, v(5)))
        assertEquals(Incoming.REPLACE_LOCAL, ConflictPolicy.incoming(v(4), v(5)))
        assertEquals(Incoming.KEEP_LOCAL_AND_PUSH, ConflictPolicy.incoming(v(6), v(5)))
        assertEquals(Incoming.IGNORE, ConflictPolicy.incoming(v(5), v(5)))
    }

    @Test fun incoming_tombstoneDeletesLocalEvenWhenLocalIsNewer() {
        assertEquals(Incoming.DELETE_LOCAL, ConflictPolicy.incoming(v(999), v(1, deleted = true)))
        assertEquals(Incoming.IGNORE, ConflictPolicy.incoming(null, v(1, deleted = true)))
    }
}
