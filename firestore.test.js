const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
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
  await testEnv.clearFirestore();
});

test("valid user creation and merge update succeed, invalid role fails", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const userRef = db.collection("bibliobf_users").doc("user_123");

  await assertSucceeds(
    userRef.set({
      id: "user_123",
      email: "issa_ouedraogo@bibliobf.bf",
      fullName: "Issa Ouedraogo",
      fullNameLower: "issa ouedraogo",
      password: "hashed_pw",
      gradeLevel: "Tle D",
      schoolName: "Lycée Bogodogo",
      city: "Ouagadougou",
      seriesOrOption: "Série D",
      preferredSubjects: "Maths,SVT",
      readingGoalPagesPerWeek: 30,
      secretQuestion: "",
      secretAnswerHash: "",
      role: "USER",
      isVerified: true,
      isProfileCompleted: true,
      photoUrl: "",
      createdAt: 1700000000000,
      updatedAt: 1700000001000,
      totalXp: 120,
      currentLevel: 2,
      activeStreakDays: 3,
      readingTimeMinutes: 45,
      documentsReadCount: 2,
      documentsDownloadedCount: 1,
      documentsPublishedCount: 0,
      pagesReadCount: 20,
      quizzesCompleted: 1,
      flashcardsMastered: 5,
      sharesCount: 0,
      corisBalance: 25,
      favoriteDocIds: ["doc_1"],
      readingProgressJson: "[]",
      dailyActivityMap: { "2026-11-22": 15 },
    })
  );

  await assertSucceeds(
    userRef.set(
      {
        id: "user_123",
        fullName: "Issa Ouedraogo",
        gradeLevel: "Tle D",
        role: "USER",
        totalXp: 150,
        updatedAt: 1700000002000,
      },
      { merge: true }
    )
  );

  await assertFails(
    db.collection("bibliobf_users").doc("user_bad").set({
      id: "user_bad",
      fullName: "Hacker",
      gradeLevel: "3e",
      role: "SUPERADMIN",
    })
  );
});

test("valid document, comment, notification, reading session succeed and unknown collection fails", async () => {
  const db = testEnv.unauthenticatedContext().firestore();

  await assertSucceeds(
    db.collection("bibliobf_documents").doc("doc_123").set({
      id: "doc_123",
      title: "Annales Maths Bac D 2024",
      gradeLevel: "Tle D",
      subject: "Mathématiques",
      docType: "Annale",
      pdfUrl: null,
      coverUrl: null,
      year: 2024,
      downloadCount: 0,
      readCount: 0,
      rating: 4.5,
      isHidden: false,
      updatedAt: 1700000000000,
    })
  );

  await assertFails(
    db.collection("bibliobf_documents").doc("doc_empty_title").set({
      id: "doc_empty_title",
      title: "",
      gradeLevel: "Tle D",
      subject: "Mathématiques",
      docType: "Annale",
    })
  );

  await assertSucceeds(
    db.collection("bibliobf_comments").doc("cmt_1").set({
      id: "cmt_1",
      docId: "doc_123",
      userId: "user_123",
      userName: "Issa",
      userGrade: "Tle D",
      text: "Merci pour ce sujet !",
      parentId: null,
      replyToUserName: null,
      createdAtMillis: 1700000000000,
    })
  );

  await assertSucceeds(
    db.collection("bibliobf_notifications").doc("notif_1").set({
      id: "notif_1",
      targetType: "ALL",
      targetGrade: null,
      targetUserId: null,
      title: "Nouveau document",
      message: "Un nouveau devoir est disponible.",
      category: "SYSTEM",
      targetDocId: "doc_123",
      createdAt: 1700000000000,
    })
  );

  await assertSucceeds(
    db.collection("bibliobf_reading_sessions").doc("user_123_doc_123").set({
      id: "user_123_doc_123",
      userId: "user_123",
      docId: "doc_123",
      pageNumber: 2,
      totalPages: 5,
      durationSeconds: 45,
      updatedAt: 1700000000000,
    })
  );

  const BlobCtor = db.app.firebase.firestore.Blob;
  await assertSucceeds(
    db.collection("bibliobf_file_chunks").doc("pdf_doc_123_c0").set({
      id: "pdf_doc_123_c0",
      fileKey: "pdf_doc_123",
      chunkIndex: 0,
      totalChunks: 1,
      mimeType: "application/pdf",
      data: BlobCtor.fromUint8Array(new Uint8Array([37, 80, 68, 70])),
      createdAt: 1700000000000,
    })
  );

  await assertFails(
    db.collection("bibliobf_file_chunks").doc("bad_chunk").set({
      id: "bad_chunk",
      fileKey: "pdf_doc_123",
      chunkIndex: -1,
      totalChunks: 1,
      mimeType: "application/pdf",
      data: "not_bytes",
      createdAt: 1700000000000,
    })
  );

  await assertSucceeds(
    db.collection("bibliobf_meta").doc("app_version").set({
      latestVersionCode: 5,
      latestVersionName: "1.0.5",
      releaseNotes: "Améliorations de performance.",
      playStoreUrl: "https://play.google.com/store/apps/details?id=com.mhdsissaogo.bibliobf.com",
      updatedAt: 1700000000000,
    })
  );

  await assertSucceeds(
    db.collection("bibliobf_meta").doc("ai_config").set({
      apiKeys: ["AIzaSyValidPrimaryKey0000000000000001"],
      disabledKeys: [],
      remoteConfigUrl: "",
      updatedAt: 1700000000000,
    })
  );

  await assertSucceeds(
    db.collection("bibliobf_meta").doc("ai_config").get()
  );

  await assertFails(
    db.collection("bibliobf_meta").doc("ai_config").set({
      apiKeys: "not-a-list",
      updatedAt: -1,
    })
  );

  await assertSucceeds(
    db.collection("bibliobf_meta").doc("ai_stats").set({
      totalRequests: 12,
      totalSuccesses: 10,
      totalQuota429s: 1,
      totalErrors: 1,
      keyMetricsJson: "[]",
      updatedAt: 1700000000000,
    })
  );

  await assertSucceeds(
    db.collection("bibliobf_app_errors").doc("err_doc_1").set({
      id: "err_doc_1",
      category: "DOCUMENT",
      title: "Impossible d'ouvrir le PDF",
      details: "Empty page count",
      docId: "doc_123",
      docTitle: "Annales Maths",
      screen: "PdfReader",
      appVersion: "1.0.5",
      deviceModel: "Pixel",
      androidVersion: "Android 14",
      userGrade: "Tle D",
      status: "OPEN",
      occurrences: 2,
      createdAt: 1700000000000,
      updatedAt: 1700000005000,
    })
  );

  await assertFails(
    db.collection("bibliobf_app_errors").doc("err_bad").set({
      id: "err_bad",
      category: "INVALID_CAT",
      title: "Bad",
      status: "OPEN",
    })
  );

  await assertFails(
    db.collection("bibliobf_meta").doc("app_version").set({
      latestVersionCode: 0,
      latestVersionName: "",
    })
  );

  await assertFails(
    db.collection("unknown_collection").doc("x").set({ hello: "world" })
  );
});
