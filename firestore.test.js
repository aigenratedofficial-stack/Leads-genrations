const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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

function sampleLead(uid, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId: uid,
    businessName: "ABC Restaurant",
    email: "abc@example.com",
    location: "Surat, Gujarat",
    category: "Restaurant",
    sampleData: true,
    duplicateFlag: false,
    researchStatus: "PENDING",
    emailStatus: "PENDING",
    followUpCount: 0,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

test("Unauthenticated users cannot read or write any user collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/leads`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/leads`).doc("lead_1").set(sampleLead(ALICE_UID))
  );
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/emailLogs`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/suppression`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/settings`).get());
});

test("Owner can create, list, update full research/AI/email maps, and delete own leads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const leadRef = aliceDb.collection(`users/${ALICE_UID}/leads`).doc("lead_1");

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/leads`).get());
  await assertSucceeds(leadRef.set(sampleLead(ALICE_UID)));

  // Action 2: Save complete nested research & Gemini AI analysis maps
  await assertSucceeds(
    leadRef.update({
      researchStatus: "ANALYZED",
      research: {
        source: "Google Places API + Website",
        placeId: "ChIJ12345",
        googleMapsUrl: "https://maps.google.com/?cid=12345",
        verifiedAddress: "Ring Road, Surat, Gujarat",
        verifiedPhone: "+91 98765 43210",
        verifiedWebsite: "https://abcrestaurant.example.com",
        googleRating: 4.6,
        reviewCount: 312,
        openingHours: "Mon-Sun 11:00 AM - 11:00 PM",
        businessDescription: "Popular family restaurant in Surat.",
        websiteSummary: "Dine-in, catering, and weekend buffet specials.",
      },
      aiAnalysis: {
        businessType: "Family Casual Dining Restaurant",
        productsServices: "Dine-in meals, weekend buffets, catering",
        marketingNeeds: "Short-form video showcases and seasonal promo creatives",
        visualContentNeeds: "Reels of signature dishes, menu promo posters",
        problemsSolved: "Boosts local footfall and Instagram discovery",
        summary: "Strong 4.6 rating with opportunity to convert reviews into Reels.",
        recommendedServices: ["Instagram Reels Editing", "AI Poster Designing"],
        personalizationFacts: ["4.6 Google rating across 312 reviews", "Located in Surat, Gujarat"],
      },
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action 3: Save generated email draft & sent metadata
  await assertSucceeds(
    leadRef.update({
      emailStatus: "SENT",
      emailDraft: {
        subject: "Creative Ideas to Grow ABC Restaurant on Instagram",
        body: "Hello ABC Restaurant Team...",
        followUpSubject: "Quick follow-up: Reel ideas for ABC Restaurant",
        followUpBody: "Hi ABC Restaurant Team, just following up...",
        lastSentMessageId: "gmail_msg_991",
        sentAtEpochMs: Date.now() - 1000,
      },
      followUpCount: 0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field ("Shadow Update")
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/leads`)
      .doc("lead_ghost")
      .set(sampleLead(ALICE_UID, { id: "lead_ghost" }))
  );

  // Reject mutating immutable createdAt
  await assertFails(
    leadRef.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/leads`)
      .doc("lead_future")
      .set(sampleLead(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  await assertSucceeds(leadRef.delete());
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection(`users/${ALICE_UID}/leads`)
      .doc("lead_1")
      .set(sampleLead(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection(`users/${ALICE_UID}/leads`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/leads`).doc("lead_1").get());
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/leads`).doc("lead_1").update({
      emailStatus: "SENT",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection(`users/${ALICE_UID}/leads`).doc("lead_1").delete());
});

test("Email audit logs are append-only (create/list allowed, update forbidden)", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const logRef = aliceDb.collection(`users/${ALICE_UID}/emailLogs`).doc("log_1");

  await assertSucceeds(
    logRef.set({
      userId: ALICE_UID,
      leadId: "lead_1",
      businessName: "ABC Restaurant",
      recipientEmail: "abc@example.com",
      senderEmail: "yash@gmail.com",
      subject: "Creative Ideas for ABC Restaurant",
      bodyPreview: "Hello ABC Restaurant Team...",
      deliveryStatus: "SENT",
      emailType: "INITIAL",
      gmailMessageId: "msg_12345",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/emailLogs`).get());
  await assertFails(logRef.update({ deliveryStatus: "FAILED" }));
});

test("Suppression list and outreach settings enforce schema bounds and ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const supRef = aliceDb.collection(`users/${ALICE_UID}/suppression`).doc("sup_1");
  await assertSucceeds(
    supRef.set({
      userId: ALICE_UID,
      email: "optout@example.com",
      reason: "UNSUBSCRIBED",
      notes: "Requested no further emails",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(supRef.update({ reason: "MANUAL_BLOCK" }));

  const settingsRef = aliceDb.collection(`users/${ALICE_UID}/settings`).doc("outreach_config");
  const ts = new Date(Date.now() - 2000);
  await assertSucceeds(
    settingsRef.set({
      userId: ALICE_UID,
      senderName: "Yash",
      senderTitle: "Video Editor & Graphic Designer",
      connectedGmail: "yash@gmail.com",
      sendingEnabled: false,
      sendingMode: "MANUAL_APPROVAL",
      dailySendLimit: 50,
      sendIntervalSeconds: 30,
      followUpAfterDays: 5,
      analyzeWebsitesEnabled: true,
      enabledServices: ["Professional Video Editing", "Instagram Reels Editing"],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    settingsRef.update({
      sendingEnabled: true,
      sendingMode: "AUTOMATIC",
      dailySendLimit: 100,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    settingsRef.update({
      dailySendLimit: 5000,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});
