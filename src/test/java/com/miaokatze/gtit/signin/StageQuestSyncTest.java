// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.signin;

import static com.miaokatze.gtit.testutil.ReflectTestHelper.set;
import static com.miaokatze.gtit.testutil.SimpleAssert.check;

import java.nio.file.Paths;
import java.util.UUID;

import com.miaokatze.gtit.reward.StageRewards;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Exact entrance UUIDs remain available to NEI without synchronizing an award table. */
public final class StageQuestSyncTest {

    private StageQuestSyncTest() {}

    public static void run() throws Exception {
        check(StageRewards.load(Paths.get("nonexistent-reward-test.json")), "bundled stage definitions");
        ByteBuf buf = Unpooled.buffer();
        try {
            StageQuestSync.create()
                .toBytes(buf);
            check(
                buf.readableBytes() == 17 * StageRewards.stageIds()
                    .size(),
                "one presence flag and UUID per stage");
            StageQuestSync received = new StageQuestSync();
            received.fromBytes(buf);
            check(
                !buf.isReadable() && StageQuestSync.current() == null,
                "decode does not publish outside the connection");
            set(StageQuestSync.class, "current", received);
            for (String id : StageRewards.stageIds()) {
                UUID quest = StageRewards.byId(id).quest;
                check(quest.equals(StageQuestSync.quest(id)) && id.equals(StageQuestSync.stage(quest)), id);
            }
            check(
                StageQuestSync.quest("unknown") == null && StageQuestSync.stage(new UUID(0, 0)) == null,
                "no guessed tier");
            SignInClientData.resetSession();
            check(StageQuestSync.current() == null, "connection reset clears stage names");
        } finally {
            StageQuestSync.clear();
            StageRewards.clear();
            buf.release();
        }
    }
}
