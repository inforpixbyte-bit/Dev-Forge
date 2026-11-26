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

test("Unauthenticated user: cannot list or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("tasks").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").set({
      userId: ALICE_UID,
      name: "Rogue",
      description: "",
      stack: "Kotlin",
      tier: "FREE",
      htmlContent: "",
      kotlinContent: "",
      architectureDoc: "",
      diagramNodesJson: "[]",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Projects: owner create, partial update, reject ghost fields & @DocumentId id", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_main").set({
      userId: ALICE_UID,
      name: "DevForge Core",
      description: "Primary cloud project",
      stack: "Kotlin + Compose",
      tier: "PRO",
      htmlContent: "<h1>Hello</h1>",
      kotlinContent: "fun main() {}",
      architectureDoc: "# Arch",
      diagramNodesJson: "[]",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_main").update({
      htmlContent: "<h1>Updated PWA</h1>",
      encryptedSecrets: "AES256:ciphertext",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_ghost").set({
      id: "proj_ghost",
      userId: ALICE_UID,
      name: "Invalid ID Field",
      description: "",
      stack: "Web",
      tier: "FREE",
      htmlContent: "",
      kotlinContent: "",
      architectureDoc: "",
      diagramNodesJson: "[]",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_main").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_future").set({
      userId: ALICE_UID,
      name: "Future",
      description: "",
      stack: "Web",
      tier: "FREE",
      htmlContent: "",
      kotlinContent: "",
      architectureDoc: "",
      diagramNodesJson: "[]",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Tasks: owner CRUD, custom column keys, enriched fields, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").set({
      userId: ALICE_UID,
      projectId: "proj_main",
      title: "Configure CI/CD Pipeline",
      summary: "Automate APK and PWA build checks",
      columnStatus: "BACKLOG",
      priority: "HIGH",
      assignee: "Core Team",
      sortOrder: 0,
      tagsCsv: "cicd, gradle",
      storyPoints: 5,
      dueDateLabel: "Sprint 14",
      checklistDone: 1,
      checklistTotal: 3,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").update({
      columnStatus: "CODE_REVIEW",
      storyPoints: 8,
      checklistDone: 2,
      sortOrder: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Invalid lowercase/space status rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").update({
      columnStatus: "invalid status",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob cannot read or modify Alice's tasks
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tasks").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("BoardColumns: custom column creation, update, immutable columnKey guard, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("boardColumns").doc("col_review").set({
      userId: ALICE_UID,
      columnKey: "CODE_REVIEW",
      title: "Code Review",
      colorHex: 0xFFA371F7,
      wipLimit: 3,
      sortOrder: 2,
      systemDefault: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("boardColumns").doc("col_review").update({
      title: "Peer Review",
      wipLimit: 4,
      sortOrder: 3,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable columnKey cannot change on update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("boardColumns").doc("col_review").update({
      columnKey: "RENAMED_KEY",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read/delete denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("boardColumns").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("boardColumns").doc("col_review").delete());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("boardColumns").doc("col_review").delete());
});

test("Workspaces, AuditLogs (immutable), and ChatMessages validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 4000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("workspaces").doc("ws_default").set({
      userId: ALICE_UID,
      name: "Core Engineering",
      tenantSlug: "core-eng",
      planTier: "TEAM_PRO",
      mfaEnforced: true,
      e2eeEnabled: true,
      memberCount: 5,
      roleSummary: "Owner: 1 | Admin: 1 | Contributor: 3",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("auditLogs").doc("log_1").set({
      userId: ALICE_UID,
      action: "DEPENDENCY_AUDIT",
      category: "DEPENDENCY",
      target: "build.gradle.kts",
      detail: "Scanned 14 dependencies; 2 updates available",
      status: "SUCCESS",
      durationMs: 420,
      createdAt: created,
    })
  );

  // Audit logs must be immutable (update/delete denied)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("auditLogs").doc("log_1").update({
      status: "WARNING",
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("auditLogs").doc("log_1").delete()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("msg_1").set({
      userId: ALICE_UID,
      projectId: "proj_main",
      senderRole: "USER",
      mode: "DEEP_THINK",
      body: "Analyze scalability bottlenecks",
      createdAt: created,
    })
  );
});
