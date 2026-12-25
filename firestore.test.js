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
const PROJ_ID = "proj_alpha_1";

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function makeProject(uid, overrides = {}) {
  const ts = new Date(Date.now() - 2000);
  return {
    userId: uid,
    name: "Pulse Chat",
    description: "Real-time messaging app",
    framework: "HTML_JS",
    status: "READY",
    versionNumber: 1,
    fileCount: 3,
    requiredEnvKeys: ["OPENAI_API_KEY"],
    setupGuide: "# Setup",
    lastSummary: "Created initial app",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

test("Unauthenticated users cannot read or write projects", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("projects").doc(PROJ_ID).set(makeProject(ALICE_UID)));
});

test("User profile strictly isolates PII to owner and blocks listing", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 2000);
  const profileRef = alice.collection("users").doc(ALICE_UID);

  await assertSucceeds(profileRef.set({
    uid: ALICE_UID,
    displayName: "Alice Builder",
    email: "alice@example.com",
    photoURL: "https://example.com/alice.png",
    accountStatus: "ACTIVE",
    createdAt: ts,
    lastLoginAt: ts,
  }));
  await assertSucceeds(profileRef.get());
  await assertSucceeds(profileRef.update({ lastLoginAt: new Date(Date.now() - 500) }));
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(alice.collection("users").get());
});

test("Owner can create, list, partially update, and delete project", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = alice.collection("users").doc(ALICE_UID).collection("projects").doc(PROJ_ID);
  await assertSucceeds(ref.set(makeProject(ALICE_UID)));
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertSucceeds(ref.update({ name: "Pulse Chat Pro", updatedAt: new Date(Date.now() - 500) }));
  await assertFails(ref.update({ createdAt: new Date(Date.now() - 100), updatedAt: new Date(Date.now() - 100) }));
  await assertFails(alice.collection("users").doc(ALICE_UID).collection("projects").doc("proj_shadow").set(makeProject(ALICE_UID, { id: "proj_shadow" })));
  await assertFails(alice.collection("users").doc(ALICE_UID).collection("projects").doc("proj_future").set(makeProject(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })));
  await assertSucceeds(ref.delete());
});

test("Cross-user access is strictly denied", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("projects").doc(PROJ_ID).set(makeProject(ALICE_UID)));
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("projects").doc(PROJ_ID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("projects").doc(PROJ_ID).update({ name: "Hacked", updatedAt: new Date(Date.now() - 500) }));
});

test("Files, messages, envKeys (no secret value), versions, and traces enforce strict schema", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const pRef = alice.collection("users").doc(ALICE_UID).collection("projects").doc(PROJ_ID);
  const ts = new Date(Date.now() - 2000);
  await assertSucceeds(pRef.set(makeProject(ALICE_UID)));

  // File
  await assertSucceeds(pRef.collection("files").doc("file_1").set({
    userId: ALICE_UID,
    projectId: PROJ_ID,
    path: "index.html",
    language: "html",
    content: "<h1>Hello</h1>",
    version: 1,
    createdAt: ts,
    updatedAt: ts,
  }));

  // Chat message
  await assertSucceeds(pRef.collection("messages").doc("msg_1").set({
    userId: ALICE_UID,
    projectId: PROJ_ID,
    role: "USER",
    content: "Build a chat app",
    attachmentNames: ["wireframe.png"],
    createdAt: ts,
  }));
  await assertFails(pRef.collection("messages").doc("msg_1").update({ content: "tamper" }));

  // EnvKey metadata only (rejects raw secretValue field!)
  await assertSucceeds(pRef.collection("envKeys").doc("env_1").set({
    userId: ALICE_UID,
    projectId: PROJ_ID,
    keyName: "OPENAI_API_KEY",
    description: "API key for LLM features",
    placeholder: "sk-your-key-here",
    required: true,
    configured: false,
    createdAt: ts,
    updatedAt: ts,
  }));
  await assertFails(pRef.collection("envKeys").doc("env_2").set({
    userId: ALICE_UID,
    projectId: PROJ_ID,
    keyName: "BAD_SECRET",
    description: "Attempt to store raw secret",
    placeholder: "sk-...",
    required: true,
    configured: true,
    secretValue: "should-be-blocked",
    createdAt: ts,
    updatedAt: ts,
  }));

  // Version & Trace
  await assertSucceeds(pRef.collection("versions").doc("ver_1").set({
    userId: ALICE_UID,
    projectId: PROJ_ID,
    versionNumber: 1,
    summary: "Initial build",
    filePaths: ["index.html"],
    createdAt: ts,
  }));
  await assertSucceeds(pRef.collection("traces").doc("tr_1").set({
    userId: ALICE_UID,
    projectId: PROJ_ID,
    runId: "run_1",
    stepIndex: 0,
    phase: "PLANNING",
    title: "Analyzing Prompt",
    status: "RUNNING",
    detail: "Inspecting requirements",
    startedAtMs: 1700000000000,
    finishedAtMs: 0,
    createdAt: ts,
    updatedAt: ts,
  }));
});
