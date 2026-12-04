const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "clinician_alice_123";
const BOB_UID = "clinician_bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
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

// --- 1. Unauthenticated Denial ---

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = pastTime();

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("reports").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("ocrScans").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("invoices").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("profile")
      .doc("clinic")
      .set({
        userId: ALICE_UID,
        clinicWordMark: "Unauthorized Clinic",
        currencySymbol: "$",
        createdAt: now,
        updatedAt: now,
      })
  );
});

// --- 2. Clinic Profile (Branding, Word-Mark & Contact Details) ---

test("ClinicProfile: owner create, partial update, shadow field rejection & cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  const profileRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("profile")
    .doc("clinic");

  // Kotlin-aligned create payload (no @DocumentId `id` field)
  await assertSucceeds(
    profileRef.set({
      userId: ALICE_UID,
      clinicWordMark: "PsyZen Clinical Care",
      tagline: "Diagnostic & Behavioral Health",
      clinicianName: "Dr. Harish",
      credentials: "MD",
      licenseNumber: "MED-99210",
      phone: "+1-555-0192",
      email: "harish@psyzen.care",
      website: "https://psyzen.care",
      address: "100 Clinical Plaza, Suite 4B",
      footerDisclaimer: "Confidential medical record.",
      currencySymbol: "$",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update preserving createdAt & userId
  await assertSucceeds(
    profileRef.update({
      clinicWordMark: "PsyZen Assessment Center",
      phone: "+1-555-0199",
      updatedAt: pastTime(1000),
    })
  );

  // Reject ghost/shadow field
  await assertFails(
    profileRef.update({
      isVerified: true,
      updatedAt: pastTime(500),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    profileRef.update({
      createdAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );

  // Cross-user isolation (PII protection)
  const bobProfileRef = bobDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("profile")
    .doc("clinic");
  await assertFails(bobProfileRef.get());
  await assertFails(bobProfileRef.update({ phone: "000" }));
});

// --- 3. Assessment Reports & Terminal Finalization Lock ---

test("AssessmentReport: owner create, update, OCR scan linkage, finalize lock & cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  const reportsCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("reports");

  // Empty subcollection list query succeeds for owner, fails for other user
  await assertSucceeds(reportsCol.get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("reports").get()
  );

  const reportRef = reportsCol.doc("report_001");
  await assertSucceeds(
    reportRef.set({
      userId: ALICE_UID,
      reportNumber: "ASR-2026-001",
      title: "Comprehensive Psychological Assessment",
      assessmentDate: "2026-12-03",
      status: "DRAFT",
      patientName: "Jane Doe",
      patientDob: "1990-05-14",
      patientIdCode: "MRN-4421",
      patientGender: "Female",
      recipientClinician: "Dr. Elena Vance",
      recipientClinic: "Pacific Neurology Clinic",
      recipientEmail: "evance@clinic.org",
      speechTranscript: "Clinical history: 3 weeks of persistent insomnia. MSE: Alert and cooperative. Diagnosis: Generalized anxiety disorder F41.1. Prescription: Escitalopram 10 mg once daily.",
      clinicalHistory: "3 weeks of persistent insomnia and work-related worry.",
      mse: "Alert, oriented x3, cooperative, anxious affect, linear thought process.",
      diagnosis: "Generalized anxiety disorder (F41.1)",
      prescription: "1. Escitalopram 10 mg once daily for 4 weeks.",
      presentingComplaint: "Referred for cognitive evaluation.",
      clinicalObservations: "Alert, oriented x3.",
      diagnosticImpression: "Mild attentional deficit.",
      recommendations: "Follow-up in 4 weeks.",
      includedScanIds: ["scan_001"],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject oversized diagnosis (> 4000 chars)
  await assertFails(
    reportsCol.doc("report_bad_dx_len").set({
      userId: ALICE_UID,
      reportNumber: "ASR-2026-001B",
      title: "Oversized Diagnosis",
      assessmentDate: "2026-12-03",
      status: "DRAFT",
      patientName: "Jane Doe",
      diagnosis: "x".repeat(4001),
      includedScanIds: [],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject @DocumentId `id` key in create payload
  await assertFails(
    reportsCol.doc("report_bad_id").set({
      id: "report_bad_id",
      userId: ALICE_UID,
      reportNumber: "ASR-2026-002",
      title: "Bad Payload",
      assessmentDate: "2026-12-03",
      status: "DRAFT",
      patientName: "Jane Doe",
      includedScanIds: [],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject tampered future timestamp
  await assertFails(
    reportsCol.doc("report_future").set({
      userId: ALICE_UID,
      reportNumber: "ASR-2026-003",
      title: "Future Timestamp",
      assessmentDate: "2026-12-03",
      status: "DRAFT",
      patientName: "Jane Doe",
      includedScanIds: [],
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Draft update with structured Clinical History / MSE / Diagnosis / Prescription succeeds
  await assertSucceeds(
    reportRef.update({
      speechTranscript: "Updated transcript with collateral lab findings.",
      clinicalHistory: "3 weeks of insomnia. Thyroid panel within normal limits.",
      mse: "Alert, oriented x4, euthymic mood, denies SI/HI.",
      diagnosis: "Generalized anxiety disorder (F41.1), Adjustment reaction.",
      prescription: "1. Escitalopram 10 mg PO daily\n2. CBT follow-up in 2 weeks",
      clinicalObservations: "Updated with OCR lab excerpt.",
      includedScanIds: ["scan_001", "scan_002"],
      updatedAt: pastTime(2000),
    })
  );

  // Finalize report (terminal transition)
  await assertSucceeds(
    reportRef.update({
      status: "FINALIZED",
      updatedAt: pastTime(1000),
    })
  );

  // Subsequent edit on FINALIZED report MUST be denied (Terminal State Locking)
  await assertFails(
    reportRef.update({
      prescription: "Tampering after finalization",
      updatedAt: pastTime(500),
    })
  );

  // Cross-user read/delete denied
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reports")
      .doc("report_001")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reports")
      .doc("report_001")
      .delete()
  );
});

// --- 4. OCR Scans Collection ---

test("OcrScan: owner create, content edit, report link update & cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  const scanRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("ocrScans")
    .doc("scan_001");

  await assertSucceeds(
    scanRef.set({
      userId: ALICE_UID,
      documentTitle: "Thyroid & CBC Lab Panel",
      sourceType: "PDF_DOCUMENT",
      extractedText: "TSH: 2.1 mIU/L (Normal). Hemoglobin: 13.8 g/dL.",
      summaryNote: "Within normal reference limits.",
      pageCount: 2,
      linkedReportId: "",
      integrated: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Action 1: edit OCR text
  await assertSucceeds(
    scanRef.update({
      documentTitle: "Verified Thyroid & CBC Panel",
      extractedText: "TSH: 2.1 mIU/L. CBC normal.",
      summaryNote: "Verified by clinician.",
      updatedAt: pastTime(2000),
    })
  );

  // Action 2: link scan to report
  await assertSucceeds(
    scanRef.update({
      linkedReportId: "report_001",
      integrated: true,
      updatedAt: pastTime(1000),
    })
  );

  // Reject invalid sourceType enum
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("ocrScans")
      .doc("scan_bad")
      .set({
        userId: ALICE_UID,
        documentTitle: "Invalid",
        sourceType: "UNKNOWN_TYPE",
        extractedText: "abc",
        pageCount: 1,
        integrated: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Cross-user read denied
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("ocrScans")
      .doc("scan_001")
      .get()
  );
});

// --- 5. Invoices & Terminal PAID Lock ---

test("Invoice: owner create, update, mark PAID lock, bounds check & cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  const invoiceRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("invoices")
    .doc("inv_001");

  await assertSucceeds(
    invoiceRef.set({
      userId: ALICE_UID,
      invoiceNumber: "INV-2026-001",
      issueDate: "2026-12-03",
      dueDate: "2026-12-17",
      status: "DRAFT",
      patientName: "Jane Doe",
      recipientName: "Dr. Elena Vance",
      recipientAddress: "Pacific Neurology Clinic",
      linkedReportId: "report_001",
      currencySymbol: "$",
      taxPercent: 5.0,
      discountCents: 0,
      subtotalCents: 25000,
      taxCents: 1250,
      totalCents: 26250,
      paymentNotes: "Bank transfer net 14 days.",
      lineItems: [
        {
          description: "Comprehensive Clinical Assessment",
          code: "90791",
          quantity: 1,
          unitPriceCents: 25000,
        },
      ],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Transition DRAFT -> ISSUED with edited totals
  await assertSucceeds(
    invoiceRef.update({
      status: "ISSUED",
      subtotalCents: 30000,
      taxCents: 1500,
      totalCents: 31500,
      updatedAt: pastTime(2000),
    })
  );

  // Transition ISSUED -> PAID (terminal lock)
  await assertSucceeds(
    invoiceRef.update({
      status: "PAID",
      updatedAt: pastTime(1000),
    })
  );

  // Mutating PAID invoice MUST fail
  await assertFails(
    invoiceRef.update({
      totalCents: 0,
      updatedAt: pastTime(500),
    })
  );

  // Cross-user access denied
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("invoices")
      .doc("inv_001")
      .get()
  );
});
