const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const MANOJ_UID = "manoj_uid_1";
const SONALI_UID = "sonali_uid_2";
const INTRUDER_UID = "intruder_uid_3";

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

test("Unauthenticated requests are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").get());
  await assertFails(unauthDb.collection("chats").get());
  await assertFails(unauthDb.collection("groups").get());
  await assertFails(unauthDb.collection("statuses").get());
  await assertFails(unauthDb.collection("calls").get());
  await assertFails(unauthDb.collection("auditLogs").get());
  await assertFails(unauthDb.collection("admins").get());
});

test("Users: public profile create/update & strict owner-only private PII isolation", async () => {
  const manojDb = testEnv.authenticatedContext(MANOJ_UID).firestore();
  const sonaliDb = testEnv.authenticatedContext(SONALI_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    manojDb.collection("users").doc(MANOJ_UID).set({
      uid: MANOJ_UID,
      displayName: "Manoj",
      about: "Available",
      online: true,
      discoverable: true,
      lastSeen: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Private PII settings strictly isolated
  await assertSucceeds(
    manojDb.collection("users").doc(MANOJ_UID).collection("private").doc("settings").set({
      uid: MANOJ_UID,
      phoneNumber: "+919876543210",
      countryCode: "+91",
      email: "manoj@example.com",
      readReceiptsEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Sonali can read Manoj's public profile via discoverable query, NOT private settings
  await assertSucceeds(sonaliDb.collection("users").where("discoverable", "==", true).get());
  await assertFails(sonaliDb.collection("users").doc(MANOJ_UID).collection("private").doc("settings").get());
  await assertFails(sonaliDb.collection("users").doc(MANOJ_UID).update({ displayName: "Hacked" }));
  // Owner can update real-time typing status on user doc; peer cannot
  await assertSucceeds(
    manojDb.collection("users").doc(MANOJ_UID).update({
      typing: true,
      typingChatId: `${MANOJ_UID}_${SONALI_UID}`,
      updatedAt: new Date(Date.now() - 600),
    })
  );
  await assertSucceeds(
    manojDb.collection("users").doc(MANOJ_UID).update({
      typing: false,
      typingChatId: null,
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(
    sonaliDb.collection("users").doc(MANOJ_UID).update({
      typing: true,
      updatedAt: new Date(Date.now() - 300),
    })
  );
  // Shadow field rejected
  await assertFails(manojDb.collection("users").doc(MANOJ_UID).update({ isAdmin: true, updatedAt: new Date(Date.now() - 500) }));
});

test("Chats & Messages: participant isolation, Kotlin payload alignment, and sender edit rules", async () => {
  const manojDb = testEnv.authenticatedContext(MANOJ_UID).firestore();
  const sonaliDb = testEnv.authenticatedContext(SONALI_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const chatId = `${MANOJ_UID}_${SONALI_UID}`;

  // Mirrors ChatRepository.getOrCreateChat checking deterministic chat doc before creation
  await assertSucceeds(manojDb.collection("chats").doc(chatId).get());
  await assertFails(intruderDb.collection("chats").doc(chatId).get());

  await assertSucceeds(
    manojDb.collection("chats").doc(chatId).set({
      participantIds: [MANOJ_UID, SONALI_UID],
      createdBy: MANOJ_UID,
      lastMessage: "",
      lastMessageType: "TEXT",
      typingUserIds: [],
      pinnedBy: [],
      mutedBy: [],
      unreadCounts: { [MANOJ_UID]: 0, [SONALI_UID]: 0 },
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    manojDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").set({
      chatId,
      senderId: MANOJ_UID,
      senderName: "Manoj",
      participantIds: [MANOJ_UID, SONALI_UID],
      type: "TEXT",
      text: "Hello Sonali!",
      deliveryStatus: "SENT",
      readBy: [],
      timestamp: now,
      updatedAt: now,
    })
  );

  // Scoped queries succeed for participants, fail for intruder
  await assertSucceeds(sonaliDb.collection("chats").where("participantIds", "array-contains", SONALI_UID).get());
  await assertSucceeds(
    sonaliDb.collection("chats").doc(chatId).collection("messages")
      .where("participantIds", "array-contains", SONALI_UID)
      .get()
  );
  await assertFails(intruderDb.collection("chats").doc(chatId).get());
  await assertFails(intruderDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").get());

  // Sonali can update deliveryStatus/readBy/reactions (including per-user dot-notation), NOT message text
  await assertSucceeds(
    sonaliDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      deliveryStatus: "READ",
      readBy: [SONALI_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    sonaliDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      [`reactions.${SONALI_UID}`]: "❤️",
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertSucceeds(
    manojDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      [`reactions.${MANOJ_UID}`]: "👍",
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(
    intruderDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      readBy: [INTRUDER_UID],
      updatedAt: new Date(Date.now() - 250),
    })
  );
  await assertFails(
    intruderDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      [`reactions.${INTRUDER_UID}`]: "🔥",
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    sonaliDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      text: "Tampered",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Calls: terminal state locking prevents reopening ENDED/REJECTED calls", async () => {
  const manojDb = testEnv.authenticatedContext(MANOJ_UID).firestore();
  const sonaliDb = testEnv.authenticatedContext(SONALI_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const callId = "call_1";

  await assertSucceeds(
    manojDb.collection("calls").doc(callId).set({
      callerId: MANOJ_UID,
      callerName: "Manoj",
      receiverId: SONALI_UID,
      receiverName: "Sonali",
      participantIds: [MANOJ_UID, SONALI_UID],
      callType: "VIDEO",
      status: "RINGING",
      startedAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    sonaliDb.collection("calls").doc(callId).update({
      status: "ENDED",
      endedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Terminal state lock rejects reopening
  await assertFails(
    manojDb.collection("calls").doc(callId).update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Contacts & PhoneLookup: owner-only saved contacts and anti-scraping get-only phone lookup", async () => {
  const manojDb = testEnv.authenticatedContext(MANOJ_UID).firestore();
  const sonaliDb = testEnv.authenticatedContext(SONALI_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Manoj publishes his exact-match phone lookup doc
  await assertSucceeds(
    manojDb.collection("phoneLookup").doc("919876543210").set({
      uid: MANOJ_UID,
      displayName: "Manoj",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Sonali can look up exact phone number via get, but CANNOT list/scrape phoneLookup
  await assertSucceeds(sonaliDb.collection("phoneLookup").doc("919876543210").get());
  await assertFails(sonaliDb.collection("phoneLookup").get());

  // Sonali saves Manoj into her private contacts subcollection
  await assertSucceeds(
    sonaliDb.collection("users").doc(SONALI_UID).collection("contacts").doc(MANOJ_UID).set({
      contactUid: MANOJ_UID,
      displayName: "Manoj",
      addedVia: "PHONE",
      phoneNumber: "+919876543210",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Manoj cannot read Sonali's private saved contacts
  await assertFails(manojDb.collection("users").doc(SONALI_UID).collection("contacts").get());
});

test("Statuses & Profile Photos: text/image stories and compressed inline data-URI avatars succeed", async () => {
  const manojDb = testEnv.authenticatedContext(MANOJ_UID).firestore();
  const sonaliDb = testEnv.authenticatedContext(SONALI_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const expiresAt = new Date(Date.now() + 24 * 60 * 60 * 1000);
  const sampleAvatarDataUri = "data:image/jpeg;base64," + "A".repeat(40000);
  const sampleStoryDataUri = "data:image/jpeg;base64," + "B".repeat(180000);

  // User creates profile with compressed data URI avatar
  await assertSucceeds(
    manojDb.collection("users").doc(MANOJ_UID).set({
      uid: MANOJ_UID,
      displayName: "Manoj",
      photoUrl: sampleAvatarDataUri,
      about: "Available",
      online: true,
      discoverable: true,
      lastSeen: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Manoj posts a TEXT story
  await assertSucceeds(
    manojDb.collection("statuses").doc("story_text_1").set({
      userId: MANOJ_UID,
      userName: "Manoj",
      userPhotoUrl: sampleAvatarDataUri,
      caption: "Good morning!",
      type: "TEXT",
      backgroundColorHex: "#4B3FE2",
      privacy: "ALL_CONTACTS",
      viewerIds: [],
      createdAt: now,
      expiresAt,
      updatedAt: now,
    })
  );

  // Manoj posts an IMAGE story with inline compressed data URI
  await assertSucceeds(
    manojDb.collection("statuses").doc("story_img_1").set({
      userId: MANOJ_UID,
      userName: "Manoj",
      userPhotoUrl: sampleAvatarDataUri,
      caption: "",
      mediaUrl: sampleStoryDataUri,
      type: "IMAGE",
      privacy: "ALL_CONTACTS",
      viewerIds: [],
      createdAt: now,
      expiresAt,
      updatedAt: now,
    })
  );

  // Sonali can list ALL_CONTACTS stories and mark viewed
  await assertSucceeds(sonaliDb.collection("statuses").where("privacy", "==", "ALL_CONTACTS").get());
  await assertSucceeds(
    sonaliDb.collection("statuses").doc("story_img_1").update({
      viewerIds: [SONALI_UID],
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Group Video Calls: multi-member call creation, join/leave, and pairwise WebRTC signals isolation", async () => {
  const THIRD_UID = "third_member_4";
  const manojDb = testEnv.authenticatedContext(MANOJ_UID).firestore();
  const sonaliDb = testEnv.authenticatedContext(SONALI_UID).firestore();
  const thirdDb = testEnv.authenticatedContext(THIRD_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const callId = "group_call_1";

  // Group video call creation with 3 participants succeeds
  await assertSucceeds(
    manojDb.collection("calls").doc(callId).set({
      callerId: MANOJ_UID,
      callerName: "Manoj",
      receiverId: "group_1",
      receiverName: "Family Group",
      participantIds: [MANOJ_UID, SONALI_UID, THIRD_UID],
      activeParticipantIds: [MANOJ_UID],
      groupCall: true,
      groupId: "group_1",
      groupName: "Family Group",
      callType: "VIDEO",
      status: "RINGING",
      startedAt: now,
      updatedAt: now,
    })
  );

  // Sonali joins activeParticipantIds and transitions RINGING -> ACCEPTED
  await assertSucceeds(
    sonaliDb.collection("calls").doc(callId).update({
      status: "ACCEPTED",
      activeParticipantIds: [MANOJ_UID, SONALI_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Third member can also join and read the call session
  await assertSucceeds(
    thirdDb.collection("calls").doc(callId).update({
      activeParticipantIds: [MANOJ_UID, SONALI_UID, THIRD_UID],
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(intruderDb.collection("calls").doc(callId).get());

  // Pairwise signal document between Manoj and Sonali
  const pairId = [MANOJ_UID, SONALI_UID].sort().join("__");
  await assertSucceeds(manojDb.collection("calls").doc(callId).collection("signals").doc(pairId).get());
  await assertSucceeds(
    manojDb.collection("calls").doc(callId).collection("signals").doc(pairId).set({
      callId,
      participantIds: [MANOJ_UID, SONALI_UID].sort(),
      callerId: MANOJ_UID,
      offerSdp: "v=0...",
      callerCandidates: ["cand1"],
      receiverCandidates: [],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Sonali can update answer & receiverCandidates; third member & intruder cannot read pairwise signal
  await assertSucceeds(
    sonaliDb.collection("calls").doc(callId).collection("signals").doc(pairId).update({
      answerSdp: "v=0-ans...",
      receiverCandidates: ["cand2"],
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(thirdDb.collection("calls").doc(callId).collection("signals").doc(pairId).get());
  await assertFails(intruderDb.collection("calls").doc(callId).collection("signals").doc(pairId).get());
});

test("Groups & Group Messages: readBy receipts and reactions for members only", async () => {
  const manojDb = testEnv.authenticatedContext(MANOJ_UID).firestore();
  const sonaliDb = testEnv.authenticatedContext(SONALI_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const groupId = "group_read_1";

  await assertSucceeds(
    manojDb.collection("groups").doc(groupId).set({
      name: "Family",
      memberIds: [MANOJ_UID, SONALI_UID],
      adminIds: [MANOJ_UID],
      createdBy: MANOJ_UID,
      lastMessage: "Group created",
      mutedBy: [],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    manojDb.collection("groups").doc(groupId).collection("messages").doc("gmsg_1").set({
      groupId,
      senderId: MANOJ_UID,
      senderName: "Manoj",
      memberIds: [MANOJ_UID, SONALI_UID],
      type: "TEXT",
      text: "Hello group!",
      reactions: {},
      readBy: [],
      timestamp: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    sonaliDb.collection("groups").doc(groupId).collection("messages").doc("gmsg_1").update({
      readBy: [SONALI_UID],
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(
    intruderDb.collection("groups").doc(groupId).collection("messages").doc("gmsg_1").update({
      readBy: [INTRUDER_UID],
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Sonali (member) can delete-for-me on gmsg_1, cannot spoof another UID or delete-for-everyone as non-admin
  await assertSucceeds(
    sonaliDb.collection("groups").doc(groupId).collection("messages").doc("gmsg_1").update({
      deletedFor: [SONALI_UID],
      updatedAt: new Date(Date.now() - 250),
    })
  );
  await assertFails(
    sonaliDb.collection("groups").doc(groupId).collection("messages").doc("gmsg_1").update({
      deletedFor: [MANOJ_UID],
      updatedAt: new Date(Date.now() - 220),
    })
  );
  await assertFails(
    sonaliDb.collection("groups").doc(groupId).collection("messages").doc("gmsg_1").update({
      text: "This message was deleted",
      deletedAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Sonali sends a photo; Manoj (group admin) can delete the photo for everyone and clear mediaUrl
  await assertSucceeds(
    sonaliDb.collection("groups").doc(groupId).collection("messages").doc("gphoto_1").set({
      groupId,
      senderId: SONALI_UID,
      senderName: "Sonali",
      memberIds: [MANOJ_UID, SONALI_UID],
      type: "IMAGE",
      text: "Picnic",
      mediaUrl: "https://example.com/pic.jpg",
      mediaName: "pic.jpg",
      reactions: {},
      readBy: [],
      deletedFor: [],
      timestamp: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    manojDb.collection("groups").doc(groupId).collection("messages").doc("gphoto_1").update({
      text: "This message was deleted",
      mediaUrl: null,
      mediaName: null,
      deletedAt: new Date(Date.now() - 150),
      updatedAt: new Date(Date.now() - 150),
    })
  );

  // Manoj sends a photo and deletes his own photo for everyone
  await assertSucceeds(
    manojDb.collection("groups").doc(groupId).collection("messages").doc("gphoto_2").set({
      groupId,
      senderId: MANOJ_UID,
      senderName: "Manoj",
      memberIds: [MANOJ_UID, SONALI_UID],
      type: "IMAGE",
      text: "",
      mediaUrl: "https://example.com/selfie.jpg",
      reactions: {},
      readBy: [],
      deletedFor: [],
      timestamp: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    manojDb.collection("groups").doc(groupId).collection("messages").doc("gphoto_2").update({
      text: "This message was deleted",
      mediaUrl: null,
      deletedAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Admin Panel & Audit Logs: append-only logging, non-admin isolation, and super-admin/delegated admin RBAC", async () => {
  const OWNER_UID = "owner_admin_uid";
  const ownerDb = testEnv.authenticatedContext(OWNER_UID, {
    email: "roym60025@gmail.com",
    email_verified: true,
  }).firestore();
  const manojDb = testEnv.authenticatedContext(MANOJ_UID, {
    email: "manoj@example.com",
    email_verified: true,
  }).firestore();
  const sonaliDb = testEnv.authenticatedContext(SONALI_UID).firestore();
  const now = new Date(Date.now() - 1500);

  // Manoj logs his own login and deletion events
  await assertSucceeds(
    manojDb.collection("auditLogs").doc("log_login_1").set({
      actorUid: MANOJ_UID,
      actorName: "Manoj",
      actorEmail: "manoj@example.com",
      category: "LOGIN",
      actionType: "GOOGLE_SIGN_IN",
      deviceInfo: "Pixel 8 • Android 15",
      timestamp: now,
    })
  );
  await assertSucceeds(
    manojDb.collection("auditLogs").doc("log_delete_1").set({
      actorUid: MANOJ_UID,
      actorName: "Manoj",
      category: "DELETE",
      actionType: "DELETE_GROUP_PHOTO_EVERYONE",
      targetType: "PHOTO",
      targetId: "gphoto_1",
      targetName: "Group: Family",
      previewText: "Photo: picnic.jpg",
      timestamp: new Date(Date.now() - 1000),
    })
  );

  // Spoofing actorUid or tampering with existing audit logs fails
  await assertFails(
    sonaliDb.collection("auditLogs").doc("log_spoof").set({
      actorUid: MANOJ_UID,
      actorName: "Manoj",
      category: "LOGIN",
      actionType: "GOOGLE_SIGN_IN",
      timestamp: now,
    })
  );
  await assertFails(
    manojDb.collection("auditLogs").doc("log_login_1").update({
      actorName: "Tampered",
    })
  );

  // Regular users cannot read auditLogs or self-elevate to /admins
  await assertFails(manojDb.collection("auditLogs").get());
  await assertFails(manojDb.collection("auditLogs").doc("log_login_1").get());
  await assertFails(manojDb.collection("auditLogs").doc("log_login_1").delete());
  await assertFails(
    manojDb.collection("admins").doc(MANOJ_UID).set({
      uid: MANOJ_UID,
      displayName: "Manoj",
      addedBy: MANOJ_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Super-admin (roym60025@gmail.com) can read all auditLogs and delegate admin access to Sonali
  await assertSucceeds(ownerDb.collection("auditLogs").get());
  await assertSucceeds(
    ownerDb.collection("admins").doc(SONALI_UID).set({
      uid: SONALI_UID,
      displayName: "Sonali",
      addedBy: OWNER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Sonali (now delegated admin) can read her own admin doc and auditLogs, but cannot promote others
  await assertSucceeds(sonaliDb.collection("admins").doc(SONALI_UID).get());
  await assertSucceeds(sonaliDb.collection("auditLogs").get());
  await assertFails(
    sonaliDb.collection("admins").doc(MANOJ_UID).set({
      uid: MANOJ_UID,
      displayName: "Manoj",
      addedBy: SONALI_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Super-admin can remove delegated admin and delete an audit log entry
  await assertSucceeds(ownerDb.collection("admins").doc(SONALI_UID).delete());
  await assertFails(sonaliDb.collection("auditLogs").get());
  await assertSucceeds(ownerDb.collection("auditLogs").doc("log_delete_1").delete());
});
