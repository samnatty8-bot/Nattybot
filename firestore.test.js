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

function validBotPayload(uid, timestamp = new Date(Date.now() - 5000)) {
  return {
    userId: uid,
    name: "WhatsApp Support Bot",
    description: "Handles pricing and hours automatically.",
    category: "SUPPORT",
    replyMode: "RULES_WITH_AI",
    targetPackages: ["com.whatsapp", "com.whatsapp.w4b"],
    aiSystemPrompt: "Be friendly and concise.",
    knowledgeBase: "Open 9am-6pm daily.",
    fallbackReply: "Thanks for messaging! We will reply soon.",
    active: true,
    ignoreGroups: true,
    cooldownSeconds: 30,
    replyDelaySeconds: 2,
    rules: [
      {
        id: "rule_1",
        trigger: "price",
        matchType: "CONTAINS",
        reply: "Hi {sender}, plans start at $0 - 100% free!",
        enabled: true,
      },
    ],
    replyCount: 0,
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

function validBotLogPayload(uid, botId = "bot_1", timestamp = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    botId,
    botName: "WhatsApp Support Bot",
    appPackage: "com.whatsapp",
    appName: "WhatsApp",
    senderName: "Maya",
    incomingMessage: "What is your price?",
    replyMessage: "Hi Maya, plans start at $0 - 100% free!",
    matchSource: "RULE",
    simulated: false,
    createdAt: timestamp,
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

test("Unauthenticated user: denied read and write on bots and botLogs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("bots").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bots")
      .doc("bot_1")
      .set(validBotPayload(ALICE_UID))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("botLogs").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("botLogs")
      .doc("log_1")
      .set(validBotLogPayload(ALICE_UID))
  );
});

test("Authenticated owner: valid bot create, list, toggle active, edit, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const botsCol = aliceDb.collection("users").doc(ALICE_UID).collection("bots");

  // Empty subcollection list succeeds
  await assertSucceeds(botsCol.get());

  // Create bot
  await assertSucceeds(botsCol.doc("bot_1").set(validBotPayload(ALICE_UID)));

  // Action 1: Toggle active
  await assertSucceeds(
    botsCol.doc("bot_1").update({
      active: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action 2: Increment replyCount
  await assertSucceeds(
    botsCol.doc("bot_1").update({
      replyCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Action 3: Full config edit (without createdAt/userId)
  await assertSucceeds(
    botsCol.doc("bot_1").update({
      name: "Universal All-Apps Bot",
      description: "Works across WhatsApp, Telegram, Instagram, and more.",
      category: "PERSONAL_AI",
      replyMode: "AI_ONLY",
      targetPackages: ["*"],
      aiSystemPrompt: "Reply helpfully.",
      knowledgeBase: "Always open.",
      fallbackReply: "Hello!",
      active: true,
      ignoreGroups: false,
      cooldownSeconds: 60,
      replyDelaySeconds: 1,
      rules: [],
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // List and get succeed
  await assertSucceeds(botsCol.get());
  await assertSucceeds(botsCol.doc("bot_1").get());

  // Delete succeeds
  await assertSucceeds(botsCol.doc("bot_1").delete());
});

test("Authenticated owner: botLogs create, list, delete succeed; update is forbidden", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const logsCol = aliceDb.collection("users").doc(ALICE_UID).collection("botLogs");

  await assertSucceeds(logsCol.doc("log_1").set(validBotLogPayload(ALICE_UID)));
  await assertSucceeds(logsCol.get());
  await assertFails(
    logsCol.doc("log_1").update({
      replyMessage: "Tampered",
    })
  );
  await assertSucceeds(logsCol.doc("log_1").delete());
});

test("Cross-user isolation: Alice cannot read, write, or delete Bob's bots or logs", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("bots")
      .doc("bob_bot")
      .set(validBotPayload(BOB_UID));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("botLogs")
      .doc("bob_log")
      .set(validBotLogPayload(BOB_UID, "bob_bot"));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobBots = aliceDb.collection("users").doc(BOB_UID).collection("bots");
  const bobLogs = aliceDb.collection("users").doc(BOB_UID).collection("botLogs");

  await assertFails(bobBots.get());
  await assertFails(bobBots.doc("bob_bot").get());
  await assertFails(bobBots.doc("alice_inject").set(validBotPayload(ALICE_UID)));
  await assertFails(bobBots.doc("bob_bot").update({ active: false, updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(bobBots.doc("bob_bot").delete());

  await assertFails(bobLogs.get());
  await assertFails(bobLogs.doc("bob_log").delete());
});

test("Security bounds: reject @DocumentId id key, ghost fields, immutable createdAt change, future timestamps, and invalid enums", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const botsCol = aliceDb.collection("users").doc(ALICE_UID).collection("bots");

  // @DocumentId `id` key must be rejected
  await assertFails(
    botsCol.doc("bot_with_id").set({
      id: "bot_with_id",
      ...validBotPayload(ALICE_UID),
    })
  );

  // Ghost field must be rejected
  await assertFails(
    botsCol.doc("bot_ghost").set({
      ...validBotPayload(ALICE_UID),
      isProUnlocked: true,
    })
  );

  // Future timestamp must be rejected
  await assertFails(
    botsCol.doc("bot_future").set(validBotPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  // Invalid enum must be rejected
  await assertFails(
    botsCol.doc("bot_bad_enum").set({
      ...validBotPayload(ALICE_UID),
      replyMode: "MAGIC_MODE",
    })
  );

  // Empty targetPackages must be rejected
  await assertFails(
    botsCol.doc("bot_no_pkg").set({
      ...validBotPayload(ALICE_UID),
      targetPackages: [],
    })
  );

  // Valid bot created, then attempt immutable createdAt update
  await assertSucceeds(botsCol.doc("bot_immutable").set(validBotPayload(ALICE_UID)));
  await assertFails(
    botsCol.doc("bot_immutable").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
