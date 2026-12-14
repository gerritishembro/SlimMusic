const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_1";
const BOB_UID = "bob_user_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write likedSongs, playlists, or history", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("likedSongs").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("likedSongs").doc("dQw4w9WgXcQ").set({
      title: "Track",
      artist: "Artist",
      durationMs: 210000,
      sourceType: "STREAM",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("playlists").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("history").get());
});

test("Owner can create, list, update, and delete likedSongs with Kotlin-aligned payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("likedSongs").doc("yt_track_01").set({
      title: "Midnight City",
      artist: "M83",
      album: "Hurry Up, We're Dreaming",
      durationMs: 243000,
      artworkUrl: "https://example.com/art.jpg",
      sourceType: "STREAM",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("likedSongs").get()
  );

  // Reject ghost field / @DocumentId 'id' leakage
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("likedSongs").doc("yt_track_02").set({
      id: "yt_track_02",
      title: "Track",
      artist: "Artist",
      durationMs: 180000,
      sourceType: "STREAM",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid sourceType
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("likedSongs").doc("yt_track_03").set({
      title: "Track",
      artist: "Artist",
      durationMs: 180000,
      sourceType: "INVALID",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("likedSongs").doc("yt_track_04").set({
      title: "Track",
      artist: "Artist",
      durationMs: 180000,
      sourceType: "STREAM",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("likedSongs").doc("yt_track_01").delete()
  );
});

test("Cross-user isolation: Bob cannot read or modify Alice's playlists or tracks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_amoled").set({
      name: "Late Night Drives",
      trackCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("playlists")
      .doc("pl_amoled")
      .collection("tracks")
      .doc("local_42")
      .set({
        title: "Resonance",
        artist: "HOME",
        durationMs: 212000,
        sourceType: "LOCAL",
        position: 0,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Partial update on playlist preserving createdAt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_amoled").update({
      name: "Midnight Drives",
      trackCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt cannot change
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_amoled").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob blocked from reading or writing Alice's data
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("playlists").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_amoled").update({
      name: "Hacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("playlists")
      .doc("pl_amoled")
      .collection("tracks")
      .doc("local_42")
      .get()
  );
});

test("Orphaned playlist track creation is rejected and history updates preserve createdAt", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Adding track to nonexistent playlist must fail (exists() guard)
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("playlists")
      .doc("missing_pl")
      .collection("tracks")
      .doc("song_1")
      .set({
        title: "Orphan",
        artist: "Nobody",
        durationMs: 100000,
        sourceType: "STREAM",
        position: 0,
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("history").doc("song_1").set({
      title: "Starboy",
      artist: "The Weeknd",
      durationMs: 230000,
      sourceType: "STREAM",
      playCount: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("history").doc("song_1").update({
      playCount: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
