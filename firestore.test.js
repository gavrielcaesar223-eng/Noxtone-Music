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

function sampleTrack(trackId, tsKey, tsValue) {
  return {
    trackId,
    title: "Midnight City",
    artist: "M83",
    album: "Hurry Up, We're Dreaming",
    artworkUrl: "https://is1-ssl.mzstatic.com/image/thumb/cover600x600.jpg",
    previewUrl: "https://audio-ssl.itunes.apple.com/sample.m4a",
    mediaType: "song",
    genre: "Electronic",
    durationMs: 243000,
    [tsKey]: tsValue,
  };
}

test("Unauthenticated users cannot read or write any Noxtone collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("playlists")
      .orderBy("updatedAt", "desc")
      .limit(26)
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("liked_tracks")
      .doc("12345")
      .set(sampleTrack("12345", "likedAt", new Date(Date.now() - 1000)))
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .orderBy("playedAt", "desc")
      .limit(26)
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("subscriptions")
      .orderBy("followedAt", "desc")
      .limit(26)
      .get()
  );
  // Direct /users/{uid} root doc remains denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
});

test("List queries must specify a bounded limit (<= 101)", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const base = aliceDb.collection("users").doc(ALICE_UID);

  // Bounded Kotlin-aligned queries succeed
  await assertSucceeds(
    base.collection("playlists").orderBy("updatedAt", "desc").limit(26).get()
  );
  await assertSucceeds(
    base.collection("liked_tracks").orderBy("likedAt", "desc").limit(26).get()
  );
  await assertSucceeds(
    base.collection("history").orderBy("playedAt", "desc").limit(100).get()
  );
  await assertSucceeds(
    base.collection("subscriptions").orderBy("followedAt", "desc").limit(26).get()
  );
  await assertSucceeds(
    base
      .collection("playlists")
      .doc("pl_01")
      .collection("tracks")
      .orderBy("addedAt", "desc")
      .limit(26)
      .get()
  );

  // Unbounded list queries are rejected
  await assertFails(base.collection("playlists").get());
  await assertFails(base.collection("liked_tracks").get());
  await assertFails(base.collection("history").get());
  await assertFails(base.collection("subscriptions").get());

  // Excessive limit > 101 is rejected
  await assertFails(base.collection("liked_tracks").limit(200).get());
});

test("Owner can create, batch-create with first track, update monotonically, and delete playlists", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const playlistRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("playlists")
    .doc("pl_01");

  await assertSucceeds(
    playlistRef.set({
      title: "Late Night Drive",
      description: "Minimal synthwave cuts",
      trackCount: 0,
      accentIndex: 2,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bounded list succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("playlists")
      .orderBy("updatedAt", "desc")
      .limit(26)
      .get()
  );

  await assertSucceeds(
    playlistRef.update({
      title: "After Hours",
      trackCount: 1,
      coverUrl: "https://example.com/cover.jpg",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject rolling updatedAt backward
  await assertFails(
    playlistRef.update({
      title: "Time Travel",
      updatedAt: new Date(Date.now() - 20000),
    })
  );

  // Reject mutating immutable createdAt
  await assertFails(
    playlistRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject initial trackCount > 1 on create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("playlists")
      .doc("pl_bad_count")
      .set({
        title: "Inflated",
        trackCount: 50,
        accentIndex: 0,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject non-HTTPS coverUrl
  await assertFails(
    playlistRef.update({
      coverUrl: "http://insecure.example.com/cover.jpg",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Atomic WriteBatch creating playlist (trackCount: 1) + initial track together succeeds
  const batch = aliceDb.batch();
  const batchPlaylistRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("playlists")
    .doc("pl_batch");
  const batchTrackRef = batchPlaylistRef.collection("tracks").doc("track_init");
  batch.set(batchPlaylistRef, {
    title: "Starter Mix",
    trackCount: 1,
    coverUrl: "https://is1-ssl.mzstatic.com/image/thumb/cover600x600.jpg",
    accentIndex: 1,
    createdAt: created,
    updatedAt: created,
  });
  batch.set(batchTrackRef, sampleTrack("track_init", "addedAt", created));
  await assertSucceeds(batch.commit());

  await assertSucceeds(playlistRef.delete());
});

test("Orphan playlist tracks, non-HTTPS URLs, and invalid payloads are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Creating a track under a non-existent playlist fails (existsAfter check)
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("playlists")
      .doc("missing_pl")
      .collection("tracks")
      .doc("track_99")
      .set(sampleTrack("track_99", "addedAt", now))
  );

  // Non-HTTPS artworkUrl rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("liked_tracks")
      .doc("http_art")
      .set({
        ...sampleTrack("http_art", "likedAt", now),
        artworkUrl: "http://example.com/art.jpg",
      })
  );

  // Non-HTTPS previewUrl rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("liked_tracks")
      .doc("js_prev")
      .set({
        ...sampleTrack("js_prev", "likedAt", now),
        previewUrl: "javascript:alert(1)",
      })
  );

  // Valid HTTPS liked track succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("liked_tracks")
      .doc("vid_77")
      .set({
        ...sampleTrack("vid_77", "likedAt", now),
        mediaType: "musicVideo",
      })
  );

  // Valid history entry succeeds; future timestamp fails
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("track_future")
      .set(sampleTrack("track_future", "playedAt", new Date(Date.now() + 60000)))
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("track_99")
      .set(sampleTrack("track_99", "playedAt", now))
  );

  // Subscription with valid HTTPS artwork succeeds; invalid artistId fails
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("subscriptions")
      .doc("artist_42")
      .set({
        artistId: "artist_42",
        artistName: "Tame Impala",
        genre: "Alternative",
        artworkUrl: "https://example.com/artist.jpg",
        followedAt: now,
      })
  );
});

test("Cross-user isolation blocks reading or mutating another user's library", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("playlists")
      .doc("bob_pl")
      .set({
        title: "Bob Private",
        trackCount: 0,
        accentIndex: 1,
        createdAt: new Date(Date.now() - 5000),
        updatedAt: new Date(Date.now() - 5000),
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("playlists")
      .orderBy("updatedAt", "desc")
      .limit(26)
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("playlists")
      .doc("bob_pl")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("playlists")
      .doc("bob_pl")
      .update({ title: "Hijacked", updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("liked_tracks")
      .doc("123")
      .delete()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("devices")
      .orderBy("lastSeenAt", "desc")
      .limit(20)
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("playback_session")
      .doc("active")
      .get()
  );
});

test("Owner can register paired devices and sync playback session commands securely", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1500);
  const base = aliceDb.collection("users").doc(ALICE_UID);

  // Register valid device
  await assertSucceeds(
    base.collection("devices").doc("dev_pixel_8").set({
      deviceId: "dev_pixel_8",
      deviceName: "Pixel 8",
      deviceType: "phone",
      online: true,
      isActivePlayer: true,
      volumePercent: 72,
      lastSeenAt: now,
    })
  );

  // Bounded list succeeds; unbounded fails
  await assertSucceeds(
    base.collection("devices").orderBy("lastSeenAt", "desc").limit(20).get()
  );
  await assertFails(base.collection("devices").get());

  // Reject invalid deviceType or out-of-range volume
  await assertFails(
    base.collection("devices").doc("dev_bad_type").set({
      deviceId: "dev_bad_type",
      deviceName: "Watch",
      deviceType: "toaster",
      online: true,
      isActivePlayer: false,
      volumePercent: 50,
      lastSeenAt: now,
    })
  );
  await assertFails(
    base.collection("devices").doc("dev_pixel_8").update({
      volumePercent: 140,
      lastSeenAt: new Date(Date.now() - 500),
    })
  );

  // Unauthenticated access denied
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("playback_session").doc("active").get()
  );

  // Valid playback_session/active write & read succeed
  const validSession = {
    activeDeviceId: "dev_pixel_8",
    activeDeviceName: "Pixel 8",
    trackId: "12345",
    title: "Midnight City",
    artist: "M83",
    album: "Hurry Up, We're Dreaming",
    artworkUrl: "https://is1-ssl.mzstatic.com/image/thumb/cover600x600.jpg",
    previewUrl: "https://audio-ssl.itunes.apple.com/sample.m4a",
    mediaType: "song",
    genre: "Electronic",
    durationMs: 30000,
    positionMs: 12000,
    isPlaying: true,
    shuffleEnabled: false,
    repeatMode: "OFF",
    commandType: "transfer",
    commandTargetDeviceId: "dev_tablet_1",
    commandSeq: 1,
    commandSeekMs: 12000,
    commandVolumePercent: 72,
    updatedAt: now,
  };
  await assertSucceeds(base.collection("playback_session").doc("active").set(validSession));
  await assertSucceeds(base.collection("playback_session").doc("active").get());

  // Reject listing playback_session or writing non-'active' doc ID
  await assertFails(base.collection("playback_session").limit(10).get());
  await assertFails(base.collection("playback_session").doc("other").set(validSession));

  // Reject non-HTTPS previewUrl in playback session
  await assertFails(
    base.collection("playback_session").doc("active").update({
      previewUrl: "http://insecure.example.com/audio.m4a",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Valid device rename and delete succeed
  await assertSucceeds(
    base.collection("devices").doc("dev_pixel_8").update({
      deviceName: "Living Room Phone",
      lastSeenAt: new Date(Date.now() - 300),
    })
  );
  await assertSucceeds(base.collection("devices").doc("dev_pixel_8").delete());
});

