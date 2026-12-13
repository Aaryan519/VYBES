const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_01";
const BOB_UID = "bob_uid_02";
const CHARLIE_UID = "charlie_uid_03";
const ADMIN_UID = "admin_uid_99";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

function futureDate(msAhead = 60000) {
  return new Date(Date.now() + msAhead);
}

function validProfile(uid, username = "alicevibe") {
  const ts = pastDate(5000);
  return {
    userId: uid,
    username,
    displayName: "Alice Synth",
    bio: "Late night beats",
    website: "https://vybes.app",
    verified: false,
    accountPrivate: false,
    suspended: false,
    listeningVisibility: "PUBLIC",
    onlineVisible: true,
    followersCount: 0,
    followingCount: 0,
    postsCount: 0,
    spotifyConnected: false,
    nowPlayingActive: false,
    favoriteGenres: ["Electronic", "Indie"],
    favoriteTracks: [],
    createdAt: ts,
    updatedAt: ts,
  };
}

function validPost(authorId) {
  const ts = pastDate(5000);
  return {
    authorId,
    authorUsername: "alicevibe",
    authorDisplayName: "Alice Synth",
    authorVerified: false,
    mediaType: "PHOTO",
    mediaUrl: "vybes://preset/music_banner",
    caption: "Midnight studio session #electronic",
    hashtags: ["electronic", "studio"],
    location: "Tokyo",
    trackTitle: "Midnight City",
    trackArtist: "M83",
    trackSpotifyUrl: "https://open.spotify.com/track/1eyzqe2QqGZUmfcPZtrIyt",
    likesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    visibility: "PUBLIC",
    status: "ACTIVE",
    createdAt: ts,
    updatedAt: ts,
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("profiles").where("suspended", "==", false).get());
  await assertFails(unauthDb.collection("posts").where("status", "==", "ACTIVE").get());
  await assertFails(unauthDb.collection("stories").where("status", "==", "ACTIVE").get());
  await assertFails(unauthDb.collection("conversations").where("participantUids", "array-contains", ALICE_UID).get());
  await assertFails(unauthDb.collection("notifications").where("recipientId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("reports").where("reporterId", "==", ALICE_UID).get());
});

test("Profiles: owner create/update works; self-verify, ghost fields, and cross-user edits fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Owner can get/observe their own profile document even before initial creation
  await assertSucceeds(aliceDb.collection("profiles").doc(ALICE_UID).get());
  // Another user cannot probe a non-existent profile document
  await assertFails(bobDb.collection("profiles").doc(ALICE_UID).get());

  // Reject self-verification on create
  await assertFails(
    aliceDb.collection("profiles").doc(ALICE_UID).set({
      ...validProfile(ALICE_UID),
      verified: true,
    })
  );

  // Reject ghost field on create
  await assertFails(
    aliceDb.collection("profiles").doc(ALICE_UID).set({
      ...validProfile(ALICE_UID),
      isAdmin: true,
    })
  );

  // Valid create succeeds
  await assertSucceeds(aliceDb.collection("profiles").doc(ALICE_UID).set(validProfile(ALICE_UID)));

  // Owner partial update succeeds
  await assertSucceeds(
    aliceDb.collection("profiles").doc(ALICE_UID).update({
      bio: "Updated bio",
      nowPlayingTitle: "Starboy",
      nowPlayingArtist: "The Weeknd",
      nowPlayingActive: true,
      updatedAt: pastDate(1000),
    })
  );

  // Owner cannot self-verify or alter createdAt
  await assertFails(
    aliceDb.collection("profiles").doc(ALICE_UID).update({
      verified: true,
      updatedAt: pastDate(1000),
    })
  );

  // Bob cannot edit Alice's bio
  await assertFails(
    bobDb.collection("profiles").doc(ALICE_UID).update({
      bio: "Hijacked",
      updatedAt: pastDate(1000),
    })
  );

  // Bob can increment followersCount by +1
  await assertSucceeds(
    bobDb.collection("profiles").doc(ALICE_UID).update({
      followersCount: 1,
      updatedAt: pastDate(1000),
    })
  );

  // Filtered discovery query succeeds; unfiltered query fails
  await assertSucceeds(bobDb.collection("profiles").where("suspended", "==", false).get());
  await assertFails(bobDb.collection("profiles").get());
});

test("PII Split: /users/{uid}/private/settings is strictly owner-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("private").doc("settings").set({
      userId: ALICE_UID,
      email: "alice@example.com",
      dateOfBirth: "1999-05-12",
      blockedUids: [],
      restrictedUids: [],
      storyVisibility: "PUBLIC",
      notifyLikes: true,
      notifyComments: true,
      notifyFollows: true,
      notifyMessages: true,
      notifyCommunities: true,
      themeMode: "DARK",
      language: "English",
      onboardingCompleted: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("private").doc("settings").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("private").doc("settings").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("private").get());
});

test("Posts, Comments & Engagement: Kotlin-aligned create, queries, like delta, and future timestamp rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Reject @DocumentId `id` field
  await assertFails(
    aliceDb.collection("posts").doc("post_bad_id").set({
      id: "post_bad_id",
      ...validPost(ALICE_UID),
    })
  );

  // Reject tampered future timestamp
  await assertFails(
    aliceDb.collection("posts").doc("post_future").set({
      ...validPost(ALICE_UID),
      createdAt: futureDate(60000),
    })
  );

  // Valid create succeeds
  await assertSucceeds(aliceDb.collection("posts").doc("post_1").set(validPost(ALICE_UID)));

  // Filtered list succeeds; unfiltered fails
  await assertSucceeds(bobDb.collection("posts").where("status", "==", "ACTIVE").get());
  await assertFails(bobDb.collection("posts").get());

  // Bob likes post (+1 allowed, +50 denied)
  await assertSucceeds(
    bobDb.collection("posts").doc("post_1").update({
      likesCount: 1,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    bobDb.collection("posts").doc("post_1").update({
      likesCount: 50,
      updatedAt: pastDate(1000),
    })
  );

  // Bob adds comment on existing post
  await assertSucceeds(
    bobDb.collection("posts").doc("post_1").collection("comments").doc("c_1").set({
      postId: "post_1",
      authorId: BOB_UID,
      authorUsername: "bobbeats",
      text: "Fire track!",
      createdAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    bobDb.collection("posts").doc("post_1").collection("comments").where("postId", "==", "post_1").get()
  );
});

test("Direct Messaging: strict participant isolation prevents non-participant reads/writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(4000);

  await assertSucceeds(
    aliceDb.collection("conversations").doc("conv_1").set({
      title: "Alice & Bob",
      groupChat: false,
      participantUids: [ALICE_UID, BOB_UID],
      participantNames: ["alicevibe", "bobbeats"],
      lastMessageText: "Check this track out",
      lastSenderId: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_1").set({
      conversationId: "conv_1",
      participantUids: [ALICE_UID, BOB_UID],
      senderId: ALICE_UID,
      senderUsername: "alicevibe",
      text: "Check this track out",
      trackTitle: "Blinding Lights",
      trackArtist: "The Weeknd",
      readByUids: [ALICE_UID],
      deleted: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob (participant) can read
  await assertSucceeds(bobDb.collection("conversations").where("participantUids", "array-contains", BOB_UID).get());
  await assertSucceeds(
    bobDb.collection("conversations").doc("conv_1").collection("messages")
      .where("conversationId", "==", "conv_1")
      .where("participantUids", "array-contains", BOB_UID)
      .get()
  );

  // Charlie (non-participant) is denied
  await assertFails(charlieDb.collection("conversations").doc("conv_1").get());
  await assertFails(charlieDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_1").get());
});

test("Admin RBAC & Email Spoofing Defense: only verified admin email can moderate reports/users", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const spoofAdminDb = testEnv.authenticatedContext(BOB_UID, {
    email: "imaryan315@gmail.com",
    email_verified: false,
  }).firestore();
  const realAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const ts = pastDate(3000);

  await assertSucceeds(aliceDb.collection("profiles").doc(ALICE_UID).set(validProfile(ALICE_UID)));
  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_1").set({
      reporterId: ALICE_UID,
      reporterUsername: "alicevibe",
      targetType: "POST",
      targetId: "post_1",
      targetLabel: "Spam post",
      reason: "Inappropriate content",
      status: "OPEN",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Spoofed unverified admin email is rejected
  await assertFails(
    spoofAdminDb.collection("reports").doc("rep_1").update({
      status: "RESOLVED",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    spoofAdminDb.collection("profiles").doc(ALICE_UID).update({
      verified: true,
      updatedAt: pastDate(1000),
    })
  );

  // Verified admin succeeds
  await assertSucceeds(realAdminDb.collection("reports").get());
  await assertSucceeds(
    realAdminDb.collection("reports").doc("rep_1").update({
      status: "RESOLVED",
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    realAdminDb.collection("profiles").doc(ALICE_UID).update({
      verified: true,
      updatedAt: pastDate(1000),
    })
  );
});

test("Instagram Parity Rules: private gender & closeFriendUids, post archive/pin/controls, highlights, and notes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const realAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const ts = pastDate(5000);

  // 1. Private settings accepts gender and closeFriendUids for owner, denied to Bob
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("private").doc("settings").set({
      userId: ALICE_UID,
      email: "alice@example.com",
      dateOfBirth: "1998-11-20",
      gender: "Non-binary",
      blockedUids: [],
      restrictedUids: [],
      closeFriendUids: [BOB_UID],
      storyVisibility: "CLOSE_FRIENDS",
      notifyLikes: true,
      notifyComments: true,
      notifyFollows: true,
      notifyMessages: true,
      notifyCommunities: true,
      themeMode: "DARK",
      language: "English",
      onboardingCompleted: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("private").doc("settings").get()
  );

  // 2. Post author can pin, hide likes, disable comments, and archive/restore — but cannot restore admin-REMOVED post
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_ig_1").set({
      ...validPost(ALICE_UID),
      pinned: false,
      hideLikeCount: false,
      commentsDisabled: false,
    })
  );
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_ig_1").update({
      pinned: true,
      hideLikeCount: true,
      commentsDisabled: true,
      status: "ARCHIVED",
      updatedAt: pastDate(1000),
    })
  );
  // Bob cannot pin or archive Alice's post
  await assertFails(
    bobDb.collection("posts").doc("post_ig_1").update({
      pinned: false,
      updatedAt: pastDate(1000),
    })
  );
  // Alice can restore her own ARCHIVED post back to ACTIVE
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_ig_1").update({
      status: "ACTIVE",
      updatedAt: pastDate(1000),
    })
  );
  // Admin removes the post -> Alice MUST NOT be able to un-remove it
  await assertSucceeds(
    realAdminDb.collection("posts").doc("post_ig_1").update({
      status: "REMOVED",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    aliceDb.collection("posts").doc("post_ig_1").update({
      status: "ACTIVE",
      updatedAt: pastDate(500),
    })
  );

  // 3. Story Highlights: owner create/delete allowed; Bob can read filtered by ownerId, cannot delete
  await assertSucceeds(
    aliceDb.collection("highlights").doc("hl_1").set({
      ownerId: ALICE_UID,
      ownerUsername: "alicevibe",
      title: "Concerts",
      coverUrl: "vybes://preset/music_banner",
      caption: "Summer tour",
      mediaUrls: ["vybes://preset/music_banner"],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(bobDb.collection("highlights").where("ownerId", "==", ALICE_UID).get());
  await assertFails(bobDb.collection("highlights").doc("hl_1").delete());
  await assertSucceeds(aliceDb.collection("highlights").doc("hl_1").delete());

  // 4. 24h Instagram Notes: doc ID must match owner UID; owner create/delete allowed; Bob cannot overwrite
  await assertFails(
    bobDb.collection("notes").doc(ALICE_UID).set({
      userId: ALICE_UID,
      username: "alicevibe",
      text: "Spoofed note",
      visibility: "FOLLOWERS",
      expiresAt: futureDate(86400000),
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("notes").doc(ALICE_UID).set({
      userId: ALICE_UID,
      username: "alicevibe",
      text: "Listening to synthwave tonight",
      trackTitle: "Midnight City",
      trackArtist: "M83",
      visibility: "FOLLOWERS",
      expiresAt: futureDate(86400000),
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(bobDb.collection("notes").where("expiresAt", ">", pastDate(1000)).get());
  await assertFails(bobDb.collection("notes").doc(ALICE_UID).delete());
  await assertSucceeds(aliceDb.collection("notes").doc(ALICE_UID).delete());
});

test("Owner & Team App Control: only verified App Owner appoints team; team moderates & manages global config", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const ts = pastDate(4000);

  // Regular user cannot appoint themselves as admin or edit global app_config
  await assertFails(
    aliceDb.collection("admins").doc(ALICE_UID).set({
      userId: ALICE_UID,
      username: "alicevibe",
      displayName: "Alice Synth",
      role: "ADMIN",
      addedByUid: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("app_config").doc("global").set({
      maintenanceMode: true,
      maintenanceMessage: "Hacked",
      announcementBanner: "",
      allowNewPosts: false,
      allowStories: false,
      allowReels: false,
      allowMessaging: false,
      updatedBy: ALICE_UID,
      updatedAt: ts,
    })
  );

  // Verified App Owner appoints Bob as Team Moderator
  await assertSucceeds(
    ownerDb.collection("admins").doc(BOB_UID).set({
      userId: BOB_UID,
      username: "bobbeats",
      displayName: "Bob Beats",
      role: "MODERATOR",
      addedByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Appointed Team Member Bob can now update global app_config and list team roster
  await assertSucceeds(bobDb.collection("admins").get());
  await assertSucceeds(
    bobDb.collection("app_config").doc("global").set({
      maintenanceMode: false,
      maintenanceMessage: "Scheduled upgrade",
      announcementBanner: "Welcome to VYBES 2.0!",
      allowNewPosts: true,
      allowStories: true,
      allowReels: true,
      allowMessaging: true,
      updatedBy: BOB_UID,
      updatedAt: pastDate(1000),
    })
  );

  // Regular user Alice CAN read global app_config so maintenance/announcements sync live
  await assertSucceeds(aliceDb.collection("app_config").doc("global").get());

  // Team Member Bob CANNOT promote Charlie or delete other team members (App Owner only)
  await assertFails(
    bobDb.collection("admins").doc(CHARLIE_UID).set({
      userId: CHARLIE_UID,
      username: "charlie",
      displayName: "Charlie",
      role: "ADMIN",
      addedByUid: BOB_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("admins").doc(BOB_UID).delete());

  // App Owner CAN promote Bob to ADMIN and later revoke Bob's team access
  await assertSucceeds(
    ownerDb.collection("admins").doc(BOB_UID).update({
      role: "ADMIN",
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(ownerDb.collection("admins").doc(BOB_UID).delete());
});

test("Music Library, Profile Visits, Post Views & Call Sessions: zero-trust isolation and validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(4000);

  // 1. Owner-only Liked Songs & Music History
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("liked_songs").doc("track_01").set({
      userId: ALICE_UID,
      trackId: "track_01",
      title: "Midnight City",
      artist: "M83",
      albumName: "Hurry Up, We're Dreaming",
      spotifyUrl: "https://open.spotify.com/track/1eyzqe2QqGZUmfcPZtrIyt",
      durationMs: 243000,
      source: "SPOTIFY_IMPORT",
      createdAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("liked_songs").doc("track_01").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("liked_songs").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("music_history").doc("track_01").set({
      userId: ALICE_UID,
      trackId: "track_01",
      title: "Midnight City",
      artist: "M83",
      source: "SPOTIFY",
      createdAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("music_history").get());

  // 2. Post viewsCount +1 increment allowed, +10 rejected
  await assertSucceeds(aliceDb.collection("posts").doc("post_views_1").set(validPost(ALICE_UID)));
  await assertSucceeds(
    bobDb.collection("posts").doc("post_views_1").update({
      viewsCount: 1,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    charlieDb.collection("posts").doc("post_views_1").update({
      viewsCount: 2,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    bobDb.collection("posts").doc("post_views_1").update({
      viewsCount: 10,
      updatedAt: pastDate(200),
    })
  );

  // 3. Profile Visits: Bob logs visit to Alice; Alice reads visitors; Charlie cannot read Alice's visitors or spoof Bob
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("profile_visits").doc(ALICE_UID).set({
      targetUserId: ALICE_UID,
      visitorId: ALICE_UID,
      visitorUsername: "alicevibe",
      visitorDisplayName: "Alice Synth",
      visitCount: 1,
      firstVisitedAt: ts,
      lastVisitedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("users").doc(ALICE_UID).collection("profile_visits").doc(BOB_UID).set({
      targetUserId: ALICE_UID,
      visitorId: BOB_UID,
      visitorUsername: "bobbeats",
      visitorDisplayName: "Bob Beats",
      visitCount: 1,
      firstVisitedAt: ts,
      lastVisitedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("users").doc(ALICE_UID).collection("profile_visits").doc(BOB_UID).update({
      visitCount: 2,
      lastVisitedAt: pastDate(1000),
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("profile_visits").get());
  await assertFails(charlieDb.collection("users").doc(ALICE_UID).collection("profile_visits").get());

  // 4. Call Sessions: participant-isolated Voice/Video Calls + new notification types
  await assertSucceeds(
    aliceDb.collection("conversations").doc("dm_alice_bob").set({
      title: "Bob Beats",
      groupChat: false,
      participantUids: [ALICE_UID, BOB_UID],
      participantNames: ["alicevibe", "bobbeats"],
      lastMessageText: "Hey!",
      lastSenderId: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("call_sessions").doc("call_1").set({
      conversationId: "dm_alice_bob",
      participantUids: [ALICE_UID, BOB_UID],
      callerId: ALICE_UID,
      callerUsername: "alicevibe",
      calleeId: BOB_UID,
      calleeUsername: "bobbeats",
      callType: "VIDEO",
      status: "RINGING",
      durationSeconds: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(bobDb.collection("call_sessions").where("participantUids", "array-contains", BOB_UID).get());
  await assertSucceeds(
    bobDb.collection("call_sessions").doc("call_1").update({
      status: "ACTIVE",
      durationSeconds: 0,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(charlieDb.collection("call_sessions").doc("call_1").get());
  await assertFails(
    charlieDb.collection("call_sessions").doc("call_1").update({
      status: "ENDED",
      durationSeconds: 5,
      updatedAt: pastDate(500),
    })
  );

  // 5. Expanded Notification types: PROFILE_VISIT & VIDEO_CALL
  await assertSucceeds(
    bobDb.collection("notifications").doc("notif_visit_1").set({
      recipientId: ALICE_UID,
      actorId: BOB_UID,
      actorUsername: "bobbeats",
      type: "PROFILE_VISIT",
      message: "@bobbeats visited your profile",
      targetId: BOB_UID,
      read: false,
      createdAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("notifications").doc("notif_call_1").set({
      recipientId: BOB_UID,
      actorId: ALICE_UID,
      actorUsername: "alicevibe",
      type: "VIDEO_CALL",
      message: "@alicevibe started a video call with you",
      targetId: "dm_alice_bob",
      read: false,
      createdAt: ts,
    })
  );
});

test("Security Audit Regression Suite: DM injection, admin private PII lock, disabled comments, story/community integrity, and call spoofing", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const ts = pastDate(5000);

  // 1. Even App Owner / Admin CANNOT read another user's private PII settings
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("private").doc("settings").set({
      userId: ALICE_UID,
      email: "alice@example.com",
      dateOfBirth: "1998-04-02",
      gender: "Female",
      blockedUids: [],
      restrictedUids: [],
      closeFriendUids: [],
      storyVisibility: "PUBLIC",
      notifyLikes: true,
      notifyComments: true,
      notifyFollows: true,
      notifyMessages: true,
      notifyCommunities: true,
      themeMode: "DARK",
      language: "English",
      onboardingCompleted: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    ownerDb.collection("users").doc(ALICE_UID).collection("private").doc("settings").get()
  );

  // 2. Non-participant Charlie CANNOT inject a message into Alice & Bob's DM conversation by forging participantUids
  await assertSucceeds(
    aliceDb.collection("conversations").doc("dm_priv_1").set({
      title: "Bob Beats",
      groupChat: false,
      participantUids: [ALICE_UID, BOB_UID],
      participantNames: ["alicevibe", "bobbeats"],
      lastMessageText: "Secret chat",
      lastSenderId: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    charlieDb.collection("conversations").doc("dm_priv_1").collection("messages").doc("inj_1").set({
      conversationId: "dm_priv_1",
      participantUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      senderId: CHARLIE_UID,
      senderUsername: "charlie",
      text: "Injected message",
      readByUids: [CHARLIE_UID],
      deleted: false,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    charlieDb.collection("conversations").doc("dm_priv_1").collection("messages").doc("inj_2").set({
      conversationId: "dm_priv_1",
      participantUids: [ALICE_UID, BOB_UID],
      senderId: CHARLIE_UID,
      senderUsername: "charlie",
      text: "Injected without self",
      readByUids: [CHARLIE_UID],
      deleted: false,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // 3. Commenting on a post with commentsDisabled == true or status == ARCHIVED is denied
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_nocomments").set({
      ...validPost(ALICE_UID),
      commentsDisabled: true,
    })
  );
  await assertFails(
    bobDb.collection("posts").doc("post_nocomments").collection("comments").doc("c_blocked").set({
      postId: "post_nocomments",
      authorId: BOB_UID,
      authorUsername: "bobbeats",
      text: "Bypassing comments disabled",
      createdAt: pastDate(1000),
    })
  );

  // 4. Story viewerUids update must be append-only for caller (wiping or forging others fails)
  await assertSucceeds(
    aliceDb.collection("stories").doc("story_sec_1").set({
      authorId: ALICE_UID,
      authorUsername: "alicevibe",
      mediaType: "TEXT",
      overlayText: "Night vibes",
      visibility: "PUBLIC",
      status: "ACTIVE",
      viewerUids: [ALICE_UID],
      reactionsCount: 0,
      expiresAt: futureDate(86400000),
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("stories").doc("story_sec_1").update({
      viewerUids: [BOB_UID], // wipes ALICE_UID
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    bobDb.collection("stories").doc("story_sec_1").update({
      viewerUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(1000),
    })
  );

  // 5. Community join/leave enforces accurate memberCount and prevents removing other members
  await assertSucceeds(
    aliceDb.collection("communities").doc("comm_sec_1").set({
      creatorId: ALICE_UID,
      creatorUsername: "alicevibe",
      name: "Synthwave Collective",
      genre: "Electronic",
      description: "Late night analog synth fans",
      memberCount: 1,
      memberUids: [ALICE_UID],
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("communities").doc("comm_sec_1").update({
      memberUids: [BOB_UID], // tries to kick Alice
      memberCount: 1,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    bobDb.collection("communities").doc("comm_sec_1").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 99, // mismatched count
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    bobDb.collection("communities").doc("comm_sec_1").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      updatedAt: pastDate(1000),
    })
  );

  // 6. Call session spoofing: Charlie cannot initiate a call inside Alice & Bob's conversation or call himself
  await assertFails(
    charlieDb.collection("call_sessions").doc("call_spoof_1").set({
      conversationId: "dm_priv_1",
      participantUids: [CHARLIE_UID, ALICE_UID],
      callerId: CHARLIE_UID,
      callerUsername: "charlie",
      calleeId: ALICE_UID,
      calleeUsername: "alicevibe",
      callType: "VOICE",
      status: "RINGING",
      durationSeconds: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("call_sessions").doc("call_self_1").set({
      conversationId: "dm_priv_1",
      participantUids: [ALICE_UID],
      callerId: ALICE_UID,
      callerUsername: "alicevibe",
      calleeId: ALICE_UID,
      calleeUsername: "alicevibe",
      callType: "VOICE",
      status: "RINGING",
      durationSeconds: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 7. Private/Followers-only playlist cannot be fetched by non-owner via direct get
  await assertSucceeds(
    aliceDb.collection("playlists").doc("pl_followers_1").set({
      ownerId: ALICE_UID,
      ownerUsername: "alicevibe",
      title: "Private Set",
      genre: "House",
      collaborative: false,
      tracks: ["Track 1"],
      visibility: "FOLLOWERS",
      likesCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(charlieDb.collection("playlists").doc("pl_followers_1").get());
  await assertSucceeds(aliceDb.collection("playlists").doc("pl_followers_1").get());
});

test("VYBES MUSIC Security Rules: artists, track rights review, copyright claims, PRIVATE playlists, and owner-only library subcollections", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const ts = pastDate(4000);

  // 1. Artist Registration: doc ID must match auth UID; self-verification rejected; valid create succeeds
  await assertFails(
    aliceDb.collection("music_artists").doc(ALICE_UID).set({
      ownerUid: ALICE_UID,
      name: "Alice Pulse",
      bio: "Independent electronic producer",
      genre: "Electronic",
      verified: true, // forbidden on create
      followersCount: 0,
      monthlyListeners: 0,
      totalPlays: 0,
      strikesCount: 0,
      suspended: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("music_artists").doc(ALICE_UID).set({
      ownerUid: BOB_UID,
      name: "Spoof Artist",
      genre: "Pop",
      verified: false,
      followersCount: 0,
      monthlyListeners: 0,
      totalPlays: 0,
      strikesCount: 0,
      suspended: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("music_artists").doc(ALICE_UID).set({
      ownerUid: ALICE_UID,
      name: "Alice Pulse",
      bio: "Independent electronic producer",
      genre: "Electronic",
      verified: false,
      followersCount: 0,
      monthlyListeners: 0,
      totalPlays: 0,
      strikesCount: 0,
      suspended: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Track Upload is STRICTLY ADMIN-ONLY: non-admin Alice CANNOT create any music_tracks doc; Admin CAN create PENDING_REVIEW or APPROVED
  const validTrack = {
    title: "Solar Drift",
    artistId: ALICE_UID,
    artistName: "Alice Pulse",
    audioUrl: "https://cdn.vybesmusic.app/audio/solar_drift.mp3",
    durationMs: 198000,
    genre: "Electronic",
    mood: "Night",
    region: "Global",
    lyricsAuthorized: true,
    licenseType: "ORIGINAL_ARTIST",
    copyrightOwner: "Alice Pulse",
    rightsVerified: false,
    status: "PENDING_REVIEW",
    playsCount: 0,
    likesCount: 0,
    uploaderUid: ADMIN_UID,
    createdAt: ts,
    updatedAt: ts,
  };
  await assertFails(
    aliceDb.collection("music_tracks").doc("trk_self_approved").set({
      ...validTrack,
      uploaderUid: ALICE_UID,
      status: "APPROVED",
      rightsVerified: true,
    })
  );
  await assertFails(
    aliceDb.collection("music_tracks").doc("trk_non_admin_denied").set({
      ...validTrack,
      uploaderUid: ALICE_UID,
    })
  );
  await assertSucceeds(ownerDb.collection("music_tracks").doc("trk_01").set(validTrack));

  // Bob cannot see PENDING_REVIEW track or approve it
  await assertFails(bobDb.collection("music_tracks").doc("trk_01").get());
  await assertFails(
    bobDb.collection("music_tracks").doc("trk_01").update({
      status: "APPROVED",
      rightsVerified: true,
      updatedAt: pastDate(1000),
    })
  );

  // App Owner CAN approve track & verify artist
  await assertSucceeds(
    ownerDb.collection("music_tracks").doc("trk_01").update({
      status: "APPROVED",
      rightsVerified: true,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    ownerDb.collection("music_artists").doc(ALICE_UID).update({
      verified: true,
      updatedAt: pastDate(1000),
    })
  );

  // Once APPROVED, Bob can read and increment playsCount by +1 (but not +100)
  await assertSucceeds(bobDb.collection("music_tracks").doc("trk_01").get());
  await assertSucceeds(
    bobDb.collection("music_tracks").doc("trk_01").update({
      playsCount: 1,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    bobDb.collection("music_tracks").doc("trk_01").update({
      playsCount: 100,
      updatedAt: pastDate(400),
    })
  );

  // 3. Copyright Claims: Bob can file OPEN claim; non-admin cannot resolve; App Owner CAN resolve & issue takedown/strike
  await assertSucceeds(
    bobDb.collection("copyright_claims").doc("claim_01").set({
      reporterUid: BOB_UID,
      reporterUsername: "bobbeats",
      trackId: "trk_01",
      trackTitle: "Solar Drift",
      artistId: ALICE_UID,
      claimantName: "Independent Rights Org",
      evidenceDetails: "Registered master recording ISRC-XX-2026-0001",
      status: "OPEN",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(aliceDb.collection("copyright_claims").doc("claim_01").get());
  await assertFails(
    bobDb.collection("copyright_claims").doc("claim_01").update({
      status: "UPHELD_TAKEDOWN",
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    ownerDb.collection("copyright_claims").doc("claim_01").update({
      status: "UPHELD_TAKEDOWN",
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    ownerDb.collection("music_tracks").doc("trk_01").update({
      status: "TAKEDOWN",
      rightsVerified: false,
      updatedAt: pastDate(400),
    })
  );
  await assertSucceeds(
    ownerDb.collection("music_artists").doc(ALICE_UID).update({
      strikesCount: 1,
      updatedAt: pastDate(400),
    })
  );

  // 4. PRIVATE playlists are strictly owner-only
  await assertSucceeds(
    aliceDb.collection("playlists").doc("pl_private_01").set({
      ownerId: ALICE_UID,
      ownerUsername: "alicevibe",
      title: "Vault Demos",
      genre: "Electronic",
      collaborative: false,
      tracks: ["Solar Drift — Alice Pulse"],
      visibility: "PRIVATE",
      likesCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(aliceDb.collection("playlists").doc("pl_private_01").get());
  await assertFails(bobDb.collection("playlists").doc("pl_private_01").get());

  // 5. Owner-only followed_artists and saved_albums subcollections
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("followed_artists").doc(ALICE_UID).set({
      userId: BOB_UID,
      artistId: ALICE_UID,
      artistName: "Alice Pulse",
      genre: "Electronic",
      createdAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("followed_artists").doc(ALICE_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("saved_albums").doc("alb_01").set({
      userId: BOB_UID,
      albumId: "alb_01",
      albumTitle: "Neon Horizon",
      artistName: "Alice Pulse",
      createdAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("saved_albums").doc("alb_01").get()
  );
});

test("Global Music Catalogue & Distribution Rules: partner RBAC, audit logs, and mandatory non-overridable admin rights guard", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const ts = pastDate(4000);

  // 1. Distribution Partners, Deliveries, Ingestion Jobs, Rights, Updates, Takedowns are strictly admin-only
  await assertFails(
    aliceDb.collection("distribution_partners").doc("partner_1").set({
      name: "Fake Label",
      ddexPartyId: "PADPIDA001",
      partnerType: "RECORD_LABEL",
      deliveryMethod: "DDEX_ERN_API",
      active: true,
      verified: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    ownerDb.collection("distribution_partners").doc("partner_1").set({
      name: "Aurora Global Records",
      ddexPartyId: "PADPIDA202601",
      partnerType: "RECORD_LABEL",
      deliveryMethod: "DDEX_ERN_API",
      endpointOrHost: "https://ddex.aurora.example",
      authorizedTerritories: ["GLOBAL"],
      active: true,
      verified: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(aliceDb.collection("distribution_partners").doc("partner_1").get());
  await assertSucceeds(ownerDb.collection("distribution_partners").doc("partner_1").get());

  // Release delivery & ingestion job audit records
  await assertSucceeds(
    ownerDb.collection("release_deliveries").doc("del_1").set({
      partnerId: "partner_1",
      partnerName: "Aurora Global Records",
      deliveryMethod: "DDEX_ERN_API",
      ddexMessageId: "MSG-2026-01",
      messageType: "NEW_RELEASE",
      status: "PUBLISHED",
      signatureValid: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("release_deliveries").doc("del_1").get());

  await assertSucceeds(
    ownerDb.collection("ingestion_jobs").doc("job_1").set({
      deliveryId: "del_1",
      partnerId: "partner_1",
      partnerName: "Aurora Global Records",
      currentStep: 15,
      totalSteps: 15,
      status: "PUBLISHED",
      retryCount: 0,
      maxRetries: 3,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("ingestion_jobs").doc("job_1").get());

  await assertSucceeds(
    ownerDb.collection("music_rights").doc("rights_1").set({
      trackId: "trk_global_01",
      isrc: "INVYB2601001",
      recordingRightsHolder: "Aurora Global Records",
      licensingAgreementId: "LIC-AURORA-2026",
      authorizedTerritories: ["IN", "US"],
      streamingPermissions: true,
      downloadPermissions: false,
      takedownStatus: "NONE",
      verified: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(aliceDb.collection("music_rights").doc("rights_1").get());

  await assertSucceeds(
    ownerDb.collection("catalogue_updates").doc("upd_1").set({
      partnerId: "partner_1",
      targetTrackId: "trk_global_01",
      updateType: "DUPLICATE_MERGED",
      summary: "Merged duplicate ISRC delivery cleanly",
      status: "APPLIED",
      createdAt: ts,
    })
  );
  await assertFails(aliceDb.collection("catalogue_updates").doc("upd_1").get());

  await assertSucceeds(
    ownerDb.collection("takedown_requests").doc("td_1").set({
      partnerId: "partner_1",
      requesterName: "Aurora Global Records",
      trackId: "trk_global_01",
      isrc: "INVYB2601001",
      reason: "Territory withdrawal",
      status: "OPEN",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(aliceDb.collection("takedown_requests").doc("td_1").get());

  // 2. MANDATORY LEGAL INVARIANT: Even verified App Owner CANNOT approve a track with rightsVerified == false,
  //    takedownActive == true, or streamingAllowed == false
  await assertSucceeds(
    ownerDb.collection("music_tracks").doc("trk_rights_guard").set({
      title: "Unverified Track",
      artistId: ALICE_UID,
      artistName: "Alice Pulse",
      audioUrl: "https://cdn.vybesmusic.app/audio/unverified.mp3",
      durationMs: 180000,
      genre: "Electronic",
      mood: "Night",
      region: "Global",
      lyricsAuthorized: true,
      licenseType: "ORIGINAL_ARTIST",
      copyrightOwner: "Alice Pulse",
      rightsVerified: false,
      streamingAllowed: true,
      takedownActive: false,
      status: "PENDING_REVIEW",
      playsCount: 0,
      likesCount: 0,
      uploaderUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Admin attempting to APPROVE while rightsVerified remains false MUST FAIL
  await assertFails(
    ownerDb.collection("music_tracks").doc("trk_rights_guard").update({
      status: "APPROVED",
      rightsVerified: false,
      updatedAt: pastDate(1000),
    })
  );

  // Admin attempting to APPROVE while takedownActive is true MUST FAIL
  await assertFails(
    ownerDb.collection("music_tracks").doc("trk_rights_guard").update({
      status: "APPROVED",
      rightsVerified: true,
      takedownActive: true,
      updatedAt: pastDate(1000),
    })
  );

  // Admin attempting to APPROVE while streamingAllowed is false MUST FAIL
  await assertFails(
    ownerDb.collection("music_tracks").doc("trk_rights_guard").update({
      status: "APPROVED",
      rightsVerified: true,
      streamingAllowed: false,
      updatedAt: pastDate(1000),
    })
  );

  // Admin CAN schedule a track when legal rights are verified, and signed-in listeners can see SCHEDULED preview metadata
  await assertSucceeds(
    ownerDb.collection("music_tracks").doc("trk_rights_guard").update({
      status: "SCHEDULED",
      rightsVerified: true,
      streamingAllowed: true,
      takedownActive: false,
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(bobDb.collection("music_tracks").doc("trk_rights_guard").get());
});

test("Instagram Connect & Complete Migration: strict owner-only isolation, token-leak block, private DM archive & PRIVATE post review", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate(2000);

  // 1. InstagramConnection: owner can write non-secret metadata, but storing raw accessToken MUST FAIL
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("instagram_connections").doc("primary").set({
      ownerId: ALICE_UID,
      sourcePlatform: "INSTAGRAM",
      instagramUserId: "ig_12345",
      instagramUsername: "alice_ig",
      status: "CONNECTED",
      accessToken: "LEAKED_SECRET_TOKEN",
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("instagram_connections").doc("primary").set({
      ownerId: ALICE_UID,
      sourcePlatform: "INSTAGRAM",
      instagramUserId: "ig_12345",
      instagramUsername: "alice_ig",
      displayName: "Alice IG",
      accountType: "CREATOR",
      status: "CONNECTED",
      tokenVaultFingerprint: "sha256_fp_abc",
    })
  );
  // Cross-user and unauthenticated reads MUST FAIL
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("instagram_connections").doc("primary").get());
  await assertFails(ownerDb.collection("users").doc(ALICE_UID).collection("instagram_connections").doc("primary").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("instagram_connections").doc("primary").get());

  // 2. ImportedConversation (private historical DM archive): strictly owner-only, readOnlyArchive must be true
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("imported_conversations").doc("conv_ig_1").set({
      ownerId: ALICE_UID,
      sourcePlatform: "INSTAGRAM",
      migrationJobId: "job_1",
      duplicateId: "dup_conv_1",
      title: "Private IG Thread",
      groupChat: false,
      readOnlyArchive: false,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("imported_conversations").doc("conv_ig_1").set({
      ownerId: ALICE_UID,
      sourcePlatform: "INSTAGRAM",
      migrationJobId: "job_1",
      duplicateId: "dup_conv_1",
      title: "Private IG Thread",
      groupChat: false,
      participantNames: ["Alice", "Maya"],
      messageCount: 2,
      readOnlyArchive: true,
    })
  );
  // Neither another user NOR even an admin can read Alice's private imported Instagram DM archive
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("imported_conversations").doc("conv_ig_1").get());
  await assertFails(ownerDb.collection("users").doc(ALICE_UID).collection("imported_conversations").doc("conv_ig_1").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("imported_conversations").doc("conv_ig_1").get());

  // 3. All remaining migration subcollections
  const subcollections = [
    ["instagram_migrations", { ownerId: ALICE_UID, sourcePlatform: "INSTAGRAM", status: "COMPLETED" }],
    ["migration_jobs", { ownerId: ALICE_UID, sourcePlatform: "INSTAGRAM", targetVisibility: "PRIVATE", status: "COMPLETED" }],
    ["migration_files", { ownerId: ALICE_UID, migrationJobId: "job_1", sourcePlatform: "INSTAGRAM", relativePath: "posts_1.json" }],
    ["migration_categories", { ownerId: ALICE_UID, migrationJobId: "job_1", sourcePlatform: "INSTAGRAM", categoryCode: "POSTS" }],
    ["migration_records", { ownerId: ALICE_UID, migrationJobId: "job_1", sourcePlatform: "INSTAGRAM", categoryCode: "POSTS", duplicateId: "dup_1" }],
    ["migration_errors", { ownerId: ALICE_UID, migrationJobId: "job_1", sourcePlatform: "INSTAGRAM", errorCode: "MISSING_MEDIA", message: "Missing file" }],
    ["imported_media", { ownerId: ALICE_UID, migrationJobId: "job_1", sourcePlatform: "INSTAGRAM", duplicateId: "dup_m1" }],
    ["migration_audit_logs", { ownerId: ALICE_UID, sourcePlatform: "INSTAGRAM", action: "MIGRATION_COMPLETED", outcome: "SUCCESS" }],
  ];
  for (const [col, payload] of subcollections) {
    await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection(col).doc("doc_1").set(payload));
    await assertFails(bobDb.collection("users").doc(ALICE_UID).collection(col).doc("doc_1").get());
    await assertFails(bobDb.collection("users").doc(ALICE_UID).collection(col).doc("doc_2").set({ ...payload, ownerId: BOB_UID }));
  }

  // Audit logs are append-only (cannot be mutated), but owner can wipe on user-controlled deletion
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("migration_audit_logs").doc("doc_1").update({
      outcome: "TAMPERED",
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("migration_audit_logs").doc("doc_1").delete()
  );

  // 4. Imported Instagram post in /posts with PRIVATE+ARCHIVED review visibility is invisible to Bob until Alice reviews & publishes
  await assertSucceeds(
    aliceDb.collection("posts").doc("ig_imported_post_1").set({
      authorId: ALICE_UID,
      authorUsername: "alice",
      authorDisplayName: "Alice",
      authorVerified: false,
      mediaType: "PHOTO",
      caption: "Imported sunset #vybes",
      hashtags: ["vybes"],
      likesCount: 0,
      commentsCount: 0,
      sharesCount: 0,
      visibility: "PRIVATE",
      visibilityReviewed: false,
      status: "ARCHIVED",
      sourcePlatform: "INSTAGRAM",
      originalContentId: "ig_post_101",
      migrationJobId: "job_1",
      duplicateId: "sha256_post_101",
      originalCreatedAtEpochMs: 1700000000000,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Bob CANNOT read Alice's unreviewed PRIVATE imported post
  await assertFails(bobDb.collection("posts").doc("ig_imported_post_1").get());
  // Alice CAN read and review/publish her own post to ACTIVE + PUBLIC
  await assertSucceeds(aliceDb.collection("posts").doc("ig_imported_post_1").get());
  await assertSucceeds(
    aliceDb.collection("posts").doc("ig_imported_post_1").update({
      status: "ACTIVE",
      visibility: "PUBLIC",
      visibilityReviewed: true,
      updatedAt: pastDate(500),
    })
  );
  // Now Bob can view the published post
  await assertSucceeds(bobDb.collection("posts").doc("ig_imported_post_1").get());
});

test("Instagram Migration Security Audit Regressions: PRIVATE post leak on update blocked, secret fields blocked across all 10 subcollections, and cross-user/admin IDOR blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const ts = pastDate(2000);

  // 1. CRITICAL FIX VERIFICATION: Author CANNOT update an imported PRIVATE post to status='ACTIVE' while visibility remains 'PRIVATE'
  await assertSucceeds(
    aliceDb.collection("posts").doc("ig_private_locked_1").set({
      authorId: ALICE_UID,
      authorUsername: "alice",
      authorDisplayName: "Alice",
      authorVerified: false,
      mediaType: "PHOTO",
      caption: "Private family album",
      hashtags: [],
      likesCount: 0,
      commentsCount: 0,
      sharesCount: 0,
      visibility: "PRIVATE",
      visibilityReviewed: false,
      status: "ARCHIVED",
      sourcePlatform: "INSTAGRAM",
      originalContentId: "ig_priv_1",
      migrationJobId: "job_audit_1",
      duplicateId: "sha256_priv_1",
      originalCreatedAtEpochMs: 1700000000000,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Attempting to set status='ACTIVE' while visibility stays 'PRIVATE' MUST FAIL (would leak into public ACTIVE feed!)
  await assertFails(
    aliceDb.collection("posts").doc("ig_private_locked_1").update({
      status: "ACTIVE",
      updatedAt: pastDate(500),
    })
  );
  // Attempting to create a PRIVATE post directly with status='ACTIVE' MUST also FAIL
  await assertFails(
    aliceDb.collection("posts").doc("ig_private_direct_active").set({
      authorId: ALICE_UID,
      authorUsername: "alice",
      authorDisplayName: "Alice",
      authorVerified: false,
      mediaType: "PHOTO",
      caption: "Direct private active leak attempt",
      hashtags: [],
      likesCount: 0,
      commentsCount: 0,
      sharesCount: 0,
      visibility: "PRIVATE",
      visibilityReviewed: false,
      status: "ACTIVE",
      sourcePlatform: "INSTAGRAM",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Non-owner Bob cannot read Alice's PRIVATE post directly
  await assertFails(bobDb.collection("posts").doc("ig_private_locked_1").get());
  // Owner CAN explicitly publish to FOLLOWERS or PUBLIC with status='ACTIVE'
  await assertSucceeds(
    aliceDb.collection("posts").doc("ig_private_locked_1").update({
      status: "ACTIVE",
      visibility: "FOLLOWERS",
      visibilityReviewed: true,
      updatedAt: pastDate(400),
    })
  );

  // 2. HIGH FIX VERIFICATION: Forbidden secret fields (password, sessionCookie, accessToken, refreshToken, clientSecret)
  //    MUST be rejected across ALL Instagram migration subcollections
  const secretSubcollections = [
    ["instagram_migrations", { ownerId: ALICE_UID, sourcePlatform: "INSTAGRAM", status: "COMPLETED", password: "raw_ig_password" }],
    ["migration_jobs", { ownerId: ALICE_UID, sourcePlatform: "INSTAGRAM", targetVisibility: "PRIVATE", status: "RUNNING", sessionCookie: "sessionid=abc" }],
    ["migration_records", { ownerId: ALICE_UID, migrationJobId: "j1", sourcePlatform: "INSTAGRAM", categoryCode: "POSTS", duplicateId: "d1", accessToken: "tok_leak" }],
    ["imported_conversations", { ownerId: ALICE_UID, migrationJobId: "j1", sourcePlatform: "INSTAGRAM", duplicateId: "c1", readOnlyArchive: true, refreshToken: "rt_leak" }],
    ["migration_audit_logs", { ownerId: ALICE_UID, sourcePlatform: "INSTAGRAM", action: "ZIP_SCANNED", outcome: "SUCCESS", clientSecret: "cs_leak" }],
  ];
  for (const [col, badPayload] of secretSubcollections) {
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).collection(col).doc("secret_leak_doc").set(badPayload)
    );
  }

  // 3. Cross-user AND Admin IDOR verification across all 10 migration subcollections
  const all10Subcollections = [
    ["instagram_connections", { ownerId: ALICE_UID, sourcePlatform: "INSTAGRAM", status: "CONNECTED" }],
    ["instagram_migrations", { ownerId: ALICE_UID, sourcePlatform: "INSTAGRAM", status: "COMPLETED" }],
    ["migration_jobs", { ownerId: ALICE_UID, sourcePlatform: "INSTAGRAM", targetVisibility: "PRIVATE", status: "COMPLETED" }],
    ["migration_files", { ownerId: ALICE_UID, migrationJobId: "j1", sourcePlatform: "INSTAGRAM", relativePath: "p.json" }],
    ["migration_categories", { ownerId: ALICE_UID, migrationJobId: "j1", sourcePlatform: "INSTAGRAM", categoryCode: "POSTS" }],
    ["migration_records", { ownerId: ALICE_UID, migrationJobId: "j1", sourcePlatform: "INSTAGRAM", categoryCode: "POSTS", duplicateId: "dup_idor" }],
    ["migration_errors", { ownerId: ALICE_UID, migrationJobId: "j1", sourcePlatform: "INSTAGRAM", errorCode: "E1", message: "m" }],
    ["imported_media", { ownerId: ALICE_UID, migrationJobId: "j1", sourcePlatform: "INSTAGRAM", duplicateId: "dup_m_idor" }],
    ["imported_conversations", { ownerId: ALICE_UID, migrationJobId: "j1", sourcePlatform: "INSTAGRAM", duplicateId: "dup_c_idor", readOnlyArchive: true }],
    ["migration_audit_logs", { ownerId: ALICE_UID, sourcePlatform: "INSTAGRAM", action: "ZIP_SCANNED", outcome: "SUCCESS" }],
  ];
  for (const [col, payload] of all10Subcollections) {
    await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection(col).doc("idor_doc").set(payload));
    // Bob cannot read or delete Alice's migration doc
    await assertFails(bobDb.collection("users").doc(ALICE_UID).collection(col).doc("idor_doc").get());
    await assertFails(bobDb.collection("users").doc(ALICE_UID).collection(col).doc("idor_doc").delete());
    // Even Admin cannot read or delete Alice's private migration data
    await assertFails(ownerDb.collection("users").doc(ALICE_UID).collection(col).doc("idor_doc").get());
    await assertFails(ownerDb.collection("users").doc(ALICE_UID).collection(col).doc("idor_doc").delete());
  }
});

test("VYBES MUSIC Artist Lyrics Portal Rules: /track_lyrics and /lyrics_submissions zero-trust verification", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate(3000);

  // 1. Unauthenticated read/write denied on both collections
  await assertFails(unauthDb.collection("track_lyrics").doc("trk_full_01").get());
  await assertFails(unauthDb.collection("lyrics_submissions").doc("sub_01").get());

  // 2. Artist Alice CANNOT self-approve a lyrics submission or submit without rights attestation
  await assertFails(
    aliceDb.collection("lyrics_submissions").doc("sub_self_approve").set({
      trackId: "trk_full_01",
      trackTitle: "Midnight Pulse",
      artistId: ALICE_UID,
      artistName: "Alice Pulse",
      submitterUid: ALICE_UID,
      syncedLyricsLrc: "[00:05.00] First line\n[01:20.00] Second line",
      plainLyrics: "First line\nSecond line",
      language: "English",
      songwriterCredits: ["Alice Pulse"],
      rightsAttested: true,
      status: "APPROVED", // forbidden for non-admin
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("lyrics_submissions").doc("sub_no_attest").set({
      trackId: "trk_full_01",
      trackTitle: "Midnight Pulse",
      artistId: ALICE_UID,
      artistName: "Alice Pulse",
      submitterUid: ALICE_UID,
      plainLyrics: "First line",
      language: "English",
      songwriterCredits: ["Alice Pulse"],
      rightsAttested: false, // forbidden
      status: "PENDING_REVIEW",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 3. Valid PENDING_REVIEW lyrics submission succeeds for Alice
  await assertSucceeds(
    aliceDb.collection("lyrics_submissions").doc("sub_01").set({
      trackId: "trk_full_01",
      trackTitle: "Midnight Pulse",
      artistId: ALICE_UID,
      artistName: "Alice Pulse",
      submitterUid: ALICE_UID,
      syncedLyricsLrc: "[00:05.00] First line\n[03:45.00] Final chorus",
      plainLyrics: "First line\nFinal chorus",
      language: "English",
      translationLanguage: "Hindi",
      translationText: "[00:05.00] Pehli line\n[03:45.00] Aakhiri chorus",
      songwriterCredits: ["Alice Pulse"],
      rightsAttested: true,
      status: "PENDING_REVIEW",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob cannot read or approve Alice's pending lyrics submission
  await assertFails(bobDb.collection("lyrics_submissions").doc("sub_01").get());
  await assertFails(
    bobDb.collection("lyrics_submissions").doc("sub_01").update({
      status: "APPROVED",
      updatedAt: pastDate(1000),
    })
  );

  // Alice cannot publish directly as verifiedRightsHolder=true / APPROVED in /track_lyrics
  await assertFails(
    aliceDb.collection("track_lyrics").doc("trk_full_01").set({
      trackId: "trk_full_01",
      trackTitle: "Midnight Pulse",
      artistId: ALICE_UID,
      artistName: "Alice Pulse",
      ownerUid: ALICE_UID,
      syncedLyricsLrc: "[00:05.00] First line",
      plainLyrics: "First line",
      language: "English",
      translations: {},
      songwriterCredits: ["Alice Pulse"],
      providerName: "VYBES Artist Lyrics Portal",
      licenseNotice: "Submitted by Alice Pulse",
      status: "APPROVED",
      verifiedRightsHolder: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Admin approves submission & publishes APPROVED lyrics to /track_lyrics/trk_full_01
  await assertSucceeds(
    ownerDb.collection("lyrics_submissions").doc("sub_01").update({
      status: "APPROVED",
      reviewerNotes: "Verified master rights",
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    ownerDb.collection("track_lyrics").doc("trk_full_01").set({
      trackId: "trk_full_01",
      trackTitle: "Midnight Pulse",
      artistId: ALICE_UID,
      artistName: "Alice Pulse",
      ownerUid: ALICE_UID,
      syncedLyricsLrc: "[00:05.00] First line\n[03:45.00] Final chorus",
      plainLyrics: "First line\nFinal chorus",
      language: "English",
      translations: { Hindi: "[00:05.00] Pehli line\n[03:45.00] Aakhiri chorus" },
      songwriterCredits: ["Alice Pulse"],
      providerName: "VYBES Artist Lyrics Portal",
      licenseNotice: "Authorized lyrics verified & published via VYBES Artist Lyrics Portal.",
      status: "APPROVED",
      verifiedRightsHolder: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Any signed-in listener (Bob) can read APPROVED lyrics, but cannot modify or delete them
  await assertSucceeds(bobDb.collection("track_lyrics").doc("trk_full_01").get());
  await assertFails(bobDb.collection("track_lyrics").doc("trk_full_01").delete());
});

test("VYBES MUSIC ENGINE Phase 10 Rules: music_preferences, followed_playlists & authorized offline_music zero-trust", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate(2000);

  // 1. Unauthenticated access denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("music_preferences").doc("prefs").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("followed_playlists").doc("pl_1").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("offline_music").doc("vybes_orig_01").get());

  // 2. Owner can save & read valid UserMusicPreferences
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("music_preferences").doc("prefs").set({
      userId: ALICE_UID,
      preferredLyricsLanguage: "Hindi",
      showSideBySideTranslation: true,
      showRomanizedLyrics: true,
      preferredAudioQuality: "LOSSLESS_FLAC",
      gaplessPlayback: true,
      personalizedRecommendations: true,
      preferredLanguages: ["Hindi", "English", "Punjabi"],
      updatedAt: ts,
    })
  );
  // Bob cannot read or overwrite Alice's music_preferences (IDOR blocked)
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("music_preferences").doc("prefs").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("music_preferences").doc("prefs").set({
      userId: ALICE_UID,
      preferredLyricsLanguage: "English",
      updatedAt: ts,
    })
  );

  // 3. Owner can follow & unfollow public playlists; cross-user IDOR denied
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("followed_playlists").doc("pl_synth_01").set({
      userId: ALICE_UID,
      playlistId: "pl_synth_01",
      title: "Midnight Synth Drive",
      creatorUsername: "novapulse",
      coverUrl: "https://example.com/cover.jpg",
      genre: "Electronic",
      createdAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("followed_playlists").doc("pl_synth_01").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("followed_playlists").doc("pl_synth_01").delete());

  // 4. Offline Music strictly requires rightsVerified == true AND downloadAllowed == true
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("offline_music").doc("unauth_preview_01").set({
      userId: ALICE_UID,
      trackId: "unauth_preview_01",
      title: "Preview Track",
      artistName: "Label Artist",
      durationMs: 30000,
      qualityTier: "HIGH_256",
      localCacheKey: "unauth_preview_01.vybesmeta",
      sizeBytes: 1024,
      licenseType: "LICENSED",
      rightsVerified: true,
      downloadAllowed: false, // MUST FAIL
      downloadedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("offline_music").doc("vybes_orig_01").set({
      userId: ALICE_UID,
      trackId: "vybes_orig_01",
      title: "Midnight Telemetry",
      artistName: "Nova Pulse",
      albumTitle: "Neon Horizon",
      durationMs: 214000,
      qualityTier: "LOSSLESS_FLAC",
      localCacheKey: "vybes_orig_01.vybesmeta",
      sizeBytes: 5136000,
      licenseType: "ORIGINAL_ARTIST",
      rightsVerified: true,
      downloadAllowed: true,
      downloadedAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("offline_music").doc("vybes_orig_01").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("offline_music").doc("vybes_orig_01").delete());
});

test("VYBES Calling: participant-isolated rooms & WebRTC signals, host controls, owner history/privacy, admin telemetry", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const ts = pastDate(2000);

  // 1. Unauthenticated denied
  await assertFails(unauthDb.collection("call_rooms").doc("room_unauth").get());
  await assertFails(unauthDb.collection("call_telemetry").get());

  // 2. Host creates a group/1:1 call room
  const roomRef = aliceDb.collection("call_rooms").doc("room_vybes_01");
  await assertSucceeds(
    roomRef.set({
      conversationId: "conv_ab",
      roomTitle: "Studio Jam Call",
      mode: "GROUP",
      callType: "VIDEO",
      transportMode: "LIVEKIT_SFU",
      hostId: ALICE_UID,
      hostUsername: "alicevibe",
      participantUids: [ALICE_UID, BOB_UID],
      participantNames: ["alicevibe", "bobbeat"],
      invitedUids: [BOB_UID],
      activeParticipantUids: [ALICE_UID],
      mutedParticipantUids: [],
      sfuRegion: "us-east-1",
      roomLocked: false,
      maxParticipants: 16,
      status: "RINGING",
      durationSeconds: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Participant Bob can read; non-participant Charlie is denied
  await assertSucceeds(bobDb.collection("call_rooms").doc("room_vybes_01").get());
  await assertFails(charlieDb.collection("call_rooms").doc("room_vybes_01").get());

  // Participant Bob can join activeParticipantUids and set ACTIVE, but CANNOT lock room or mute Alice
  await assertSucceeds(
    bobDb.collection("call_rooms").doc("room_vybes_01").update({
      activeParticipantUids: [ALICE_UID, BOB_UID],
      status: "ACTIVE",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    bobDb.collection("call_rooms").doc("room_vybes_01").update({
      roomLocked: true,
      updatedAt: pastDate(900),
    })
  );
  await assertFails(
    bobDb.collection("call_rooms").doc("room_vybes_01").update({
      mutedParticipantUids: [ALICE_UID],
      updatedAt: pastDate(900),
    })
  );

  // Host Alice CAN mute Bob, lock room, and invite Charlie
  await assertSucceeds(
    roomRef.update({
      participantUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      participantNames: ["alicevibe", "bobbeat", "charlie99"],
      mutedParticipantUids: [BOB_UID],
      roomLocked: true,
      updatedAt: pastDate(800),
    })
  );

  // 3. WebRTC Signals strictly restricted to room participants
  await assertSucceeds(
    aliceDb.collection("call_rooms").doc("room_vybes_01").collection("signals").doc("sig_offer_1").set({
      roomId: "room_vybes_01",
      senderId: ALICE_UID,
      targetUid: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      signalType: "OFFER",
      payload: "v=0\r\no=- 12345 2 IN IP4 127.0.0.1\r\n",
      createdAt: ts,
    })
  );
  // Spoofing senderId fails
  await assertFails(
    bobDb.collection("call_rooms").doc("room_vybes_01").collection("signals").doc("sig_spoof").set({
      roomId: "room_vybes_01",
      senderId: ALICE_UID,
      targetUid: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      signalType: "ANSWER",
      payload: "spoofed",
      createdAt: ts,
    })
  );
  // Signal updates are immutable
  await assertFails(
    aliceDb.collection("call_rooms").doc("room_vybes_01").collection("signals").doc("sig_offer_1").update({
      payload: "tampered",
    })
  );

  // 4. Owner-only call_history & call_privacy
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("call_history").doc("hist_1").set({
      userId: ALICE_UID,
      roomId: "room_vybes_01",
      conversationId: "conv_ab",
      mode: "GROUP",
      callType: "VIDEO",
      direction: "OUTGOING",
      outcome: "ANSWERED",
      peerName: "Studio Jam Call",
      participantUids: [ALICE_UID, BOB_UID],
      participantNames: ["alicevibe", "bobbeat"],
      durationSeconds: 185,
      sfuRegion: "us-east-1",
      startedAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("call_history").doc("hist_1").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("call_history").doc("hist_1").delete());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("call_privacy").doc("default").set({
      userId: ALICE_UID,
      allowCallsFrom: "FOLLOWERS",
      silenceUnknownCallers: true,
      relayCallsThroughTurn: false,
      allowGroupInvites: true,
      spamProtectionEnabled: true,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("call_privacy").doc("default").get());

  // 5. Call telemetry: signed-in user can write own telemetry, ONLY admin can read/list
  await assertSucceeds(
    aliceDb.collection("call_telemetry").doc("tel_1").set({
      userId: ALICE_UID,
      roomId: "room_vybes_01",
      mode: "GROUP",
      callType: "VIDEO",
      transportMode: "LIVEKIT_SFU",
      region: "us-east-1",
      eventType: "CONNECTED",
      setupLatencyMs: 420,
      rttMs: 38,
      jitterMs: 6,
      packetLossPct: 0,
      usedTurnRelay: false,
      createdAt: ts,
    })
  );
  await assertFails(aliceDb.collection("call_telemetry").get());
  await assertFails(bobDb.collection("call_telemetry").doc("tel_1").get());
  await assertSucceeds(adminDb.collection("call_telemetry").get());

  // 6. Call abuse reports: reporter can file & read own, cannot report self, admin can moderate
  await assertFails(
    aliceDb.collection("call_abuse_reports").doc("rep_self").set({
      reporterId: ALICE_UID,
      reporterUsername: "alicevibe",
      roomId: "room_vybes_01",
      reportedUid: ALICE_UID,
      reportedUsername: "alicevibe",
      category: "SPAM_CALLS",
      details: "Self report should fail",
      status: "OPEN",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("call_abuse_reports").doc("rep_1").set({
      reporterId: ALICE_UID,
      reporterUsername: "alicevibe",
      roomId: "room_vybes_01",
      reportedUid: CHARLIE_UID,
      reportedUsername: "charlie99",
      category: "SPAM_CALLS",
      details: "Repeated unsolicited call attempts",
      status: "OPEN",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("call_abuse_reports").doc("rep_1").get());
  await assertSucceeds(
    adminDb.collection("call_abuse_reports").doc("rep_1").update({
      status: "ACTION_TAKEN",
      updatedAt: pastDate(500),
    })
  );
});

test("Security Audit Hardening: Calling privilege escalation, signal leakage, room lock bypass, private playlist hijack, DM spoofing, listening room hijack, and CC offline rights", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(5000);

  // 1. Setup call room hosted by Alice with Bob & Charlie invited, then locked by host
  await assertSucceeds(
    aliceDb.collection("call_rooms").doc("sec_room_01").set({
      conversationId: "conv_sec",
      roomTitle: "Security Test Room",
      mode: "GROUP",
      callType: "VIDEO",
      transportMode: "WEBRTC_P2P",
      hostId: ALICE_UID,
      hostUsername: "alicevibe",
      participantUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      participantNames: ["alicevibe", "bobbeat", "charlie99"],
      invitedUids: [BOB_UID, CHARLIE_UID],
      activeParticipantUids: [ALICE_UID, BOB_UID],
      mutedParticipantUids: [],
      sfuRegion: "us-east-1",
      roomLocked: false,
      maxParticipants: 8,
      status: "RINGING",
      durationSeconds: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("call_rooms").doc("sec_room_01").update({
      status: "ACTIVE",
      roomLocked: true,
      updatedAt: pastDate(3000),
    })
  );

  // PoC 1a: Non-host Bob CANNOT send MUTE_REQUEST or KICK_PARTICIPANT signals to Alice
  await assertFails(
    bobDb.collection("call_rooms").doc("sec_room_01").collection("signals").doc("sig_evil_kick").set({
      roomId: "sec_room_01",
      senderId: BOB_UID,
      targetUid: ALICE_UID,
      participantUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      signalType: "KICK_PARTICIPANT",
      payload: "kicked",
      createdAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("call_rooms").doc("sec_room_01").collection("signals").doc("sig_evil_mute").set({
      roomId: "sec_room_01",
      senderId: BOB_UID,
      targetUid: ALICE_UID,
      participantUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      signalType: "MUTE_REQUEST",
      payload: "muted",
      createdAt: ts,
    })
  );

  // Host Alice CAN send MUTE_REQUEST signal
  await assertSucceeds(
    aliceDb.collection("call_rooms").doc("sec_room_01").collection("signals").doc("sig_host_mute").set({
      roomId: "sec_room_01",
      senderId: ALICE_UID,
      targetUid: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      signalType: "MUTE_REQUEST",
      payload: "HOST_MUTED",
      createdAt: ts,
    })
  );

  // PoC 1b: Non-host Bob CANNOT leak WebRTC signals to outsider UID by spoofing participantUids
  await assertFails(
    bobDb.collection("call_rooms").doc("sec_room_01").collection("signals").doc("sig_leak").set({
      roomId: "sec_room_01",
      senderId: BOB_UID,
      targetUid: ALICE_UID,
      participantUids: [ALICE_UID, BOB_UID, "outsider_attacker_uid"],
      signalType: "OFFER",
      payload: "v=0",
      createdAt: ts,
    })
  );

  // PoC 1c: Inactive participant Charlie CANNOT bypass roomLocked == true to join activeParticipantUids
  await assertFails(
    charlieDb.collection("call_rooms").doc("sec_room_01").update({
      activeParticipantUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      updatedAt: pastDate(1000),
    })
  );

  // PoC 1d: Participant Bob CANNOT spoof Alice as screenSharingUid, but CAN set self or clear
  await assertFails(
    bobDb.collection("call_rooms").doc("sec_room_01").update({
      screenSharingUid: ALICE_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    bobDb.collection("call_rooms").doc("sec_room_01").update({
      screenSharingUid: BOB_UID,
      updatedAt: pastDate(900),
    })
  );

  // PoC 2: Private collaborative playlist CANNOT be hijacked or liked by non-owner Bob
  await assertSucceeds(
    aliceDb.collection("playlists").doc("priv_collab_pl").set({
      ownerId: ALICE_UID,
      ownerUsername: "alicevibe",
      title: "Private Draft Mix",
      genre: "Electronic",
      collaborative: true,
      tracks: ["Track A"],
      visibility: "PRIVATE",
      likesCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("playlists").doc("priv_collab_pl").update({
      tracks: ["Track A", "Hijacked Track"],
      updatedAt: pastDate(1000),
    })
  );

  // PoC 3: Conversation participant Bob CANNOT spoof lastSenderId or typingUid as Alice
  await assertSucceeds(
    aliceDb.collection("conversations").doc("conv_spoof_test").set({
      title: "Alice & Bob",
      groupChat: false,
      participantUids: [ALICE_UID, BOB_UID],
      participantNames: ["alicevibe", "bobbeat"],
      lastMessageText: "Hey",
      lastSenderId: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("conversations").doc("conv_spoof_test").update({
      lastMessageText: "Fake message from Alice",
      lastSenderId: ALICE_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    bobDb.collection("conversations").doc("conv_spoof_test").update({
      typingUid: ALICE_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc("conv_spoof_test").update({
      lastMessageText: "Real reply from Bob",
      lastSenderId: BOB_UID,
      typingUid: "",
      updatedAt: pastDate(900),
    })
  );

  // PoC 4: Listening room participant Bob CANNOT kick host Alice or wipe queue
  await assertSucceeds(
    aliceDb.collection("listening_rooms").doc("lr_sec_01").set({
      hostId: ALICE_UID,
      hostUsername: "alicevibe",
      title: "Late Night Synth",
      genre: "Electronic",
      queue: ["Song 1"],
      participantUids: [ALICE_UID],
      participantNames: ["alicevibe"],
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("listening_rooms").doc("lr_sec_01").update({
      participantUids: [BOB_UID],
      participantNames: ["bobbeat"],
      queue: [],
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    bobDb.collection("listening_rooms").doc("lr_sec_01").update({
      participantUids: [ALICE_UID, BOB_UID],
      participantNames: ["alicevibe", "bobbeat"],
      queue: ["Song 1", "Song 2"],
      updatedAt: pastDate(900),
    })
  );

  // PoC 5: Authorized Creative Commons Jamendo track caches offline, unverified/unlicensed fails
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("offline_music").doc("jamendo_track_123").set({
      userId: ALICE_UID,
      trackId: "jamendo_track_123",
      title: "Neon Horizon",
      artistName: "Synth Lab",
      durationMs: 215000,
      qualityTier: "HIGH_256",
      localCacheKey: "jamendo_track_123.audio",
      sizeBytes: 4200000,
      licenseType: "CC_BY_SA",
      rightsVerified: true,
      downloadAllowed: true,
      downloadedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("offline_music").doc("pirated_track_999").set({
      userId: ALICE_UID,
      trackId: "pirated_track_999",
      title: "Unauthorized Track",
      artistName: "Unknown",
      durationMs: 215000,
      qualityTier: "HIGH_256",
      localCacheKey: "pirated_track_999.audio",
      sizeBytes: 4200000,
      licenseType: "CC_BY_SA",
      rightsVerified: false,
      downloadAllowed: true,
      downloadedAt: ts,
    })
  );
});

test("VYBES Complete Music Platform: Admin-only uploads, immutable audit logs, processing jobs, genres, collaborative playlist RBAC, and SELECTED_FRIENDS music activity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const ts = pastDate(4000);

  // 1. Non-admin cannot create/delete music_albums, music_genres, audio_processing_jobs, music_audit_logs
  await assertFails(
    aliceDb.collection("music_albums").doc("alb_non_admin").set({
      artistId: ALICE_UID,
      artistName: "Alice",
      ownerUid: ALICE_UID,
      title: "Unauthorized Album",
      genre: "Pop",
      trackIds: [],
      totalDurationMs: 0,
      savesCount: 0,
      status: "APPROVED",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    adminDb.collection("music_albums").doc("alb_admin_01").set({
      artistId: ADMIN_UID,
      artistName: "VYBES Official",
      ownerUid: ADMIN_UID,
      title: "Neon Midnight",
      genre: "Electronic",
      trackIds: ["trk_1"],
      totalDurationMs: 240000,
      savesCount: 0,
      status: "APPROVED",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(
    aliceDb.collection("music_genres").doc("synthwave").set({
      name: "Synthwave",
      slug: "synthwave",
      description: "Retro",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    adminDb.collection("music_genres").doc("synthwave").set({
      name: "Synthwave",
      slug: "synthwave",
      description: "Retro analog synths",
      accentHex: "#7C3AED",
      featured: true,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(aliceDb.collection("music_genres").doc("synthwave").get());
  await assertFails(aliceDb.collection("music_genres").doc("synthwave").delete());

  // 2. Audio processing jobs: strictly admin-only
  await assertFails(
    aliceDb.collection("audio_processing_jobs").doc("job_01").set({
      trackId: "trk_1",
      adminUid: ALICE_UID,
      sourceFormat: "FLAC",
      sourceSizeBytes: 5242880,
      sourceBitrateKbps: 1411,
      status: "QUEUED",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    adminDb.collection("audio_processing_jobs").doc("job_01").set({
      trackId: "trk_1",
      adminUid: ADMIN_UID,
      sourceFormat: "FLAC",
      sourceSizeBytes: 5242880,
      sourceBitrateKbps: 1411,
      targetVariants: ["LOW_64", "STANDARD_128", "HIGH_256", "ULTRA_320", "ORIGINAL"],
      status: "QUEUED",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(aliceDb.collection("audio_processing_jobs").doc("job_01").get());
  await assertSucceeds(adminDb.collection("audio_processing_jobs").doc("job_01").get());

  // 3. Immutable music_audit_logs: admin can create & read; nobody (not even admin!) can update or delete
  await assertFails(
    aliceDb.collection("music_audit_logs").doc("audit_01").set({
      adminUid: ALICE_UID,
      adminEmail: "alice@example.com",
      action: "TRACK_UPLOADED",
      targetType: "TRACK",
      targetId: "trk_1",
      summary: "Fake audit",
      createdAt: ts,
    })
  );
  await assertSucceeds(
    adminDb.collection("music_audit_logs").doc("audit_01").set({
      adminUid: ADMIN_UID,
      adminEmail: "imaryan315@gmail.com",
      action: "TRACK_UPLOADED",
      targetType: "TRACK",
      targetId: "trk_1",
      summary: "Published Neon Midnight",
      createdAt: ts,
    })
  );
  await assertFails(aliceDb.collection("music_audit_logs").doc("audit_01").get());
  await assertSucceeds(adminDb.collection("music_audit_logs").doc("audit_01").get());
  await assertFails(adminDb.collection("music_audit_logs").doc("audit_01").update({ summary: "Tampered" }));
  await assertFails(adminDb.collection("music_audit_logs").doc("audit_01").delete());

  // 4. Collaborative Playlist RBAC: OWNER=Alice, EDITOR=Bob, VIEWER=Charlie
  await assertSucceeds(
    aliceDb.collection("playlists").doc("collab_pl_01").set({
      ownerId: ALICE_UID,
      ownerUsername: "alicevibe",
      title: "Studio Collab",
      genre: "Electronic",
      collaborative: true,
      editorUids: [BOB_UID],
      invitedCollaboratorUids: [],
      viewerUids: [CHARLIE_UID],
      tracks: ["Song A — Artist 1"],
      visibility: "PUBLIC",
      likesCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Editor Bob CAN update tracks & add playlist_tracks item
  await assertSucceeds(
    bobDb.collection("playlists").doc("collab_pl_01").update({
      tracks: ["Song A — Artist 1", "Song B — Artist 2"],
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    bobDb.collection("playlists").doc("collab_pl_01").collection("playlist_tracks").doc("pt_1").set({
      playlistId: "collab_pl_01",
      trackId: "trk_b",
      title: "Song B",
      artistName: "Artist 2",
      addedByUid: BOB_UID,
      position: 1,
      addedAt: ts,
    })
  );
  // Viewer Charlie CANNOT update tracks or add playlist_tracks item
  await assertFails(
    charlieDb.collection("playlists").doc("collab_pl_01").update({
      tracks: ["Hijacked"],
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    charlieDb.collection("playlists").doc("collab_pl_01").collection("playlist_tracks").doc("pt_2").set({
      playlistId: "collab_pl_01",
      trackId: "trk_c",
      title: "Hijack",
      artistName: "Charlie",
      addedByUid: CHARLIE_UID,
      position: 2,
      addedAt: ts,
    })
  );

  // 5. Music Activity privacy: SELECTED_FRIENDS allows Bob, denies Charlie
  await assertSucceeds(
    aliceDb.collection("music_activity").doc(ALICE_UID).set({
      userId: ALICE_UID,
      username: "alicevibe",
      trackId: "trk_1",
      trackTitle: "Midnight Pulse",
      artistName: "Nova Pulse",
      visibility: "SELECTED_FRIENDS",
      allowedViewerUids: [BOB_UID],
      updatedAt: ts,
    })
  );
  await assertSucceeds(bobDb.collection("music_activity").doc(ALICE_UID).get());
  await assertFails(charlieDb.collection("music_activity").doc(ALICE_UID).get());

  // 6. Owner-only music_queue, music_recommendations & new 6 quality tiers (AUTO/LOW_64/ULTRA_320/ORIGINAL)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("music_queue").doc("active").set({
      userId: ALICE_UID,
      trackIds: ["trk_1", "trk_2"],
      currentIndex: 0,
      positionMs: 0,
      repeatMode: "ALL",
      shuffleEnabled: true,
      qualityTier: "AUTO",
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("music_queue").doc("active").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("music_preferences").doc("prefs").set({
      userId: ALICE_UID,
      preferredLyricsLanguage: "Original",
      preferredAudioQuality: "ULTRA_320",
      gaplessPlayback: true,
      personalizedRecommendations: true,
      updatedAt: ts,
    })
  );
});

test("Granular Music RBAC: OWNER, MUSIC_ADMIN, MUSIC_EDITOR, and USER enforce exact catalog permissions", async () => {
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "imaryan315@gmail.com",
    email_verified: true,
  }).firestore();
  const musicAdminUid = "music_admin_uid";
  const musicEditorUid = "music_editor_uid";
  const musicAdminDb = testEnv.authenticatedContext(musicAdminUid).firestore();
  const musicEditorDb = testEnv.authenticatedContext(musicEditorUid).firestore();
  const regularUserDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(5000);

  // 1. Owner delegates MUSIC_ADMIN and MUSIC_EDITOR roles in admins/{uid}
  await assertSucceeds(
    ownerDb.collection("admins").doc(musicAdminUid).set({
      userId: musicAdminUid,
      username: "musicadmin",
      displayName: "Music Admin",
      role: "MUSIC_ADMIN",
      addedByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    ownerDb.collection("admins").doc(musicEditorUid).set({
      userId: musicEditorUid,
      username: "musiceditor",
      displayName: "Music Editor",
      role: "MUSIC_EDITOR",
      addedByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Non-owner cannot self-promote or create admin roles
  await assertFails(
    regularUserDb.collection("admins").doc(CHARLIE_UID).set({
      userId: CHARLIE_UID,
      username: "charlie",
      displayName: "Charlie",
      role: "MUSIC_ADMIN",
      addedByUid: CHARLIE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const trackPayload = (id) => ({
    artistId: "art_vybes_1",
    artistName: "Nova Pulse",
    uploaderUid: musicAdminUid,
    title: "Granular RBAC Track",
    albumTitle: "Studio Sessions",
    genre: "Electronic",
    mood: "Chill",
    region: "Global",
    lyricsAuthorized: true,
    audioUrl: "https://cdn.vybes.app/rbac_track.mp3",
    durationMs: 215000,
    licenseType: "ORIGINAL_ARTIST",
    copyrightOwner: "Nova Pulse",
    rightsVerified: true,
    streamingAllowed: true,
    downloadAllowed: true,
    status: "APPROVED",
    playsCount: 0,
    likesCount: 0,
    createdAt: ts,
    updatedAt: ts,
  });

  // 2. Regular user & MUSIC_EDITOR CANNOT upload new tracks
  await assertFails(regularUserDb.collection("music_tracks").doc("trk_denied_user").set(trackPayload("trk_denied_user")));
  await assertFails(musicEditorDb.collection("music_tracks").doc("trk_denied_editor").set(trackPayload("trk_denied_editor")));

  // 3. MUSIC_ADMIN CAN upload and publish/unpublish tracks
  await assertSucceeds(musicAdminDb.collection("music_tracks").doc("trk_rbac_1").set(trackPayload("trk_rbac_1")));
  await assertSucceeds(
    musicAdminDb.collection("music_tracks").doc("trk_rbac_1").update({
      status: "REJECTED",
      updatedAt: pastDate(2000),
    })
  );
  await assertSucceeds(
    musicAdminDb.collection("music_tracks").doc("trk_rbac_1").update({
      status: "APPROVED",
      updatedAt: pastDate(1500),
    })
  );

  // 4. MUSIC_EDITOR CAN update metadata & lyrics, CANNOT change audioUrl, status, or delete
  await assertSucceeds(
    musicEditorDb.collection("music_tracks").doc("trk_rbac_1").update({
      title: "Granular RBAC Track (Remastered)",
      lyricsPlain: "Verified official lyrics line",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    musicEditorDb.collection("music_tracks").doc("trk_rbac_1").update({
      audioUrl: "https://evil.example.com/hijack.mp3",
      updatedAt: pastDate(900),
    })
  );
  await assertFails(
    musicEditorDb.collection("music_tracks").doc("trk_rbac_1").update({
      status: "REJECTED",
      updatedAt: pastDate(800),
    })
  );
  await assertFails(musicEditorDb.collection("music_tracks").doc("trk_rbac_1").delete());

  // 5. MUSIC_ADMIN CANNOT permanently hard-delete catalog tracks; OWNER CAN delete
  await assertFails(musicAdminDb.collection("music_tracks").doc("trk_rbac_1").delete());
  await assertSucceeds(ownerDb.collection("music_tracks").doc("trk_rbac_1").delete());
});











