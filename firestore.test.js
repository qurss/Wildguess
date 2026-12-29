const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validEntry(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    displayName: "Oyuncu",
    bestScore: 12,
    bestAnimalScore: 12,
    bestHunterScore: 0,
    totalWins: 1,
    totalGrazePoints: 7,
    lastSpecies: "SHEEP",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated user cannot read or write leaderboard", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    db.collection("leaderboard").where("bestScore", ">=", 0).orderBy("bestScore", "desc").limit(25).get()
  );
  await assertFails(db.collection("leaderboard").doc(ALICE_UID).set(validEntry(ALICE_UID)));
});

test("Authenticated owner can create and monotonically update leaderboard entry", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    db.collection("leaderboard").doc(ALICE_UID).set(validEntry(ALICE_UID, { createdAt: created, updatedAt: created }))
  );

  await assertSucceeds(
    db.collection("leaderboard").doc(ALICE_UID).update({
      displayName: "KoyunUstasi",
      bestScore: 25,
      bestAnimalScore: 18,
      bestHunterScore: 25,
      totalWins: 2,
      totalGrazePoints: 13,
      lastSpecies: "DEER",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject score downgrade
  await assertFails(
    db.collection("leaderboard").doc(ALICE_UID).update({
      bestScore: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt tamper
  await assertFails(
    db.collection("leaderboard").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field / @DocumentId id injection
  await assertFails(
    db.collection("leaderboard").doc(ALICE_UID + "_extra").set(validEntry(ALICE_UID + "_extra", { id: "bad" }))
  );

  // Reject invalid species enum & future timestamp
  await assertFails(
    db.collection("leaderboard").doc(ALICE_UID).update({
      lastSpecies: "DRAGON",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    db.collection("leaderboard").doc(ALICE_UID).update({
      bestScore: 30,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Cross-user writes are rejected; bounded leaderboard query succeeds", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("leaderboard").doc(BOB_UID).set(validEntry(BOB_UID, { displayName: "Bob", bestScore: 40 }));
    await adminDb.collection("leaderboard").doc(ALICE_UID).set(validEntry(ALICE_UID, { displayName: "Alice", bestScore: 22 }));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("leaderboard").doc(BOB_UID).update({ bestScore: 999, updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(aliceDb.collection("leaderboard").doc(BOB_UID).delete());

  // Exact Kotlin query succeeds
  await assertSucceeds(
    aliceDb
      .collection("leaderboard")
      .where("bestScore", ">=", 0)
      .orderBy("bestScore", "desc")
      .limit(25)
      .get()
  );

  // Unbounded or oversized list query fails
  await assertFails(aliceDb.collection("leaderboard").get());
  await assertFails(
    aliceDb.collection("leaderboard").where("bestScore", ">=", 0).orderBy("bestScore", "desc").limit(100).get()
  );
});

function validRoom(roomId, hostUid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    roomId,
    status: "WAITING",
    species: "SHEEP",
    mapSeed: 424242,
    hostUid,
    hostName: "Alice",
    guestUid: "",
    guestName: "",
    hostX: 0,
    hostY: 0,
    hostZ: 0,
    hostYaw: 0,
    hostAction: "IDLE",
    guestX: 16,
    guestY: 0,
    guestZ: 0,
    guestYaw: 0,
    guestPitch: 0,
    guestScoping: false,
    guestShotSeq: 0,
    guestShotDirX: 0,
    guestShotDirY: 0,
    guestShotDirZ: -1,
    winnerRole: "",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Online room lifecycle: host creates, guest joins, each updates only own side", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const malloryDb = testEnv.authenticatedContext("mallory_999").firestore();

  // Host creates room
  await assertSucceeds(aliceDb.collection("rooms").doc("AB12C").set(validRoom("AB12C", ALICE_UID)));
  // Invalid lowercase or wrong-length code fails
  await assertFails(aliceDb.collection("rooms").doc("abc").set(validRoom("abc", ALICE_UID)));
  // Host cannot self-join
  await assertFails(
    aliceDb.collection("rooms").doc("AB12C").update({
      guestUid: ALICE_UID,
      guestName: "Alice",
      status: "PLAYING",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Guest joins WAITING -> PLAYING
  await assertSucceeds(
    bobDb.collection("rooms").doc("AB12C").update({
      guestUid: BOB_UID,
      guestName: "Bob",
      status: "PLAYING",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Host updates only host fields
  await assertSucceeds(
    aliceDb.collection("rooms").doc("AB12C").update({
      hostX: 3.5,
      hostY: 0.2,
      hostZ: -2.1,
      hostYaw: 1.2,
      hostAction: "GRAZE",
      updatedAt: new Date(Date.now() - 800),
    })
  );
  // Host cannot spoof guest shot
  await assertFails(
    aliceDb.collection("rooms").doc("AB12C").update({
      guestShotSeq: 1,
      updatedAt: new Date(Date.now() - 700),
    })
  );

  // Guest updates only guest fields + shot sequence
  await assertSucceeds(
    bobDb.collection("rooms").doc("AB12C").update({
      guestX: 10.5,
      guestY: 0.4,
      guestZ: -4.2,
      guestYaw: -1.1,
      guestPitch: 0.1,
      guestScoping: true,
      guestShotSeq: 1,
      guestShotDirX: -0.9,
      guestShotDirY: 0.0,
      guestShotDirZ: 0.3,
      updatedAt: new Date(Date.now() - 600),
    })
  );
  // Guest cannot tamper host coords or downgrade shotSeq
  await assertFails(
    bobDb.collection("rooms").doc("AB12C").update({
      hostX: 99,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc("AB12C").update({
      guestShotSeq: 0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Third party cannot update or delete active room
  await assertFails(malloryDb.collection("rooms").doc("AB12C").delete());
  await assertFails(
    malloryDb.collection("rooms").doc("AB12C").update({
      status: "FINISHED",
      winnerRole: "HUNTER",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Guest finishes match & host deletes room to free quota
  await assertSucceeds(
    bobDb.collection("rooms").doc("AB12C").update({
      status: "FINISHED",
      winnerRole: "HUNTER",
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertSucceeds(aliceDb.collection("rooms").doc("AB12C").delete());
});

test("Bounded waiting rooms query succeeds; unbounded fails", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("rooms").doc("XY78Z").set(validRoom("XY78Z", ALICE_UID));
  });
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(bobDb.collection("rooms").where("status", "==", "WAITING").limit(5).get());
  await assertFails(bobDb.collection("rooms").get());
  await assertFails(bobDb.collection("rooms").where("status", "==", "WAITING").limit(50).get());
});
