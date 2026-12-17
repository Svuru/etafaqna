import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const PROD_PROJECT_ID = "gen-lang-client-0790708955";
const PROD_DATABASE_ID = "ai-studio-android-etafaqna-1cf41f7b-a86d-4141-8bcb-ff47bd517e1b";
const STAGING_PACKAGE_NAME = "com.aistudio.etafaqna.rqmxkp.staging";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(__dirname, "..", "..", "..");

export function validateStagingPreviewConfig(
  configPath = path.join(__dirname, "..", "wrangler.toml")
) {
  const config = fs.readFileSync(configPath, "utf8");
  // The checked-in config uses simple tables. Require both explicit boolean
  // values (not inherited defaults, strings or duplicate assignments).
  const parts = config.split(/^\s*\[([^\]\r\n]+)\]\s*(?:#[^\r\n]*)?$/m);
  const stagingIndexes = parts.flatMap((part, index) =>
    index % 2 === 1 && part.trim() === "env.staging" ? [index] : []
  );
  const disabled = (section) => {
    const settings = section.match(/^\s*preview_urls\s*=.*$/gm) || [];
    return settings.length === 1 && /^\s*preview_urls\s*=\s*false\s*(?:#.*)?$/.test(settings[0]);
  };
  if (!disabled(parts[0]) || stagingIndexes.length !== 1 || !disabled(parts[stagingIndexes[0] + 1])) {
    throw new Error("STAGING_GUARD_FAILED: Set preview_urls = false explicitly in default and [env.staging] configuration.");
  }
}

export function validateStagingIsolation({
  stagingProjectId,
  stagingDatabaseId,
  androidPackageName = "",
  androidGoogleServicesPath = path.join(repoRoot, "app", "src", "staging", "google-services.json"),
  skipAndroidCheck = false
}) {
  const projectId = String(stagingProjectId || "").trim();
  const databaseId = String(stagingDatabaseId || "").trim();
  const pkg = String(androidPackageName || "").trim();

  if (!projectId) {
    throw new Error("STAGING_GUARD_FAILED: STAGING_PROJECT_ID is empty.");
  }
  if (projectId === PROD_PROJECT_ID) {
    throw new Error(`STAGING_GUARD_FAILED: Refusing to run against production Firebase project (${PROD_PROJECT_ID}).`);
  }
  if (!databaseId) {
    throw new Error("STAGING_GUARD_FAILED: STAGING_DATABASE_ID is empty (use '(default)' for Spark staging).");
  }
  if (databaseId === PROD_DATABASE_ID) {
    throw new Error(`STAGING_GUARD_FAILED: Refusing to run against production Firestore database (${PROD_DATABASE_ID}).`);
  }
  if (pkg && pkg !== STAGING_PACKAGE_NAME) {
    throw new Error(
      `STAGING_GUARD_FAILED: ANDROID_PACKAGE_NAME ('${pkg}') must equal '${STAGING_PACKAGE_NAME}' in staging.`
    );
  }
  if (!skipAndroidCheck) {
    if (!fs.existsSync(androidGoogleServicesPath)) {
      throw new Error(
        `STAGING_GUARD_FAILED: Missing staging config ${androidGoogleServicesPath}. Register ${STAGING_PACKAGE_NAME} on your Spark staging project first.`
      );
    }
    const raw = JSON.parse(fs.readFileSync(androidGoogleServicesPath, "utf8"));
    const androidProjectId = String(raw?.project_info?.project_id || "").trim();
    if (!androidProjectId) {
      throw new Error("STAGING_GUARD_FAILED: project_info.project_id missing from staging google-services.json.");
    }
    if (androidProjectId === PROD_PROJECT_ID) {
      throw new Error(
        `STAGING_GUARD_FAILED: staging google-services.json targets production project (${PROD_PROJECT_ID}). Replace it with your staging google-services.json first.`
      );
    }
    if (androidProjectId !== projectId) {
      throw new Error(
        `STAGING_GUARD_FAILED: Mismatch between staging google-services.json (${androidProjectId}) and STAGING_PROJECT_ID (${projectId}).`
      );
    }
    const clients = Array.isArray(raw?.client) ? raw.client : [];
    const hasStagingClient = clients.some(
      (c) => String(c?.client_info?.android_client_info?.package_name || "").trim() === STAGING_PACKAGE_NAME
    );
    if (!hasStagingClient) {
      throw new Error(
        `STAGING_GUARD_FAILED: staging google-services.json is missing Android client '${STAGING_PACKAGE_NAME}'.`
      );
    }
  }
  return {
    ok: true,
    stagingProjectId: projectId,
    stagingDatabaseId: databaseId,
    stagingPackageName: STAGING_PACKAGE_NAME
  };
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const skipAndroidCheck = process.argv.includes("--skip-android");
  try {
    validateStagingPreviewConfig();
    const out = validateStagingIsolation({
      stagingProjectId: process.env.STAGING_PROJECT_ID,
      stagingDatabaseId: process.env.STAGING_DATABASE_ID || "(default)",
      androidPackageName: process.env.ANDROID_PACKAGE_NAME || "",
      skipAndroidCheck
    });
    console.log(
      `STAGING_GUARD_OK: project=${out.stagingProjectId} database=${out.stagingDatabaseId} package=${out.stagingPackageName}`
    );
  } catch (err) {
    console.error(err.message);
    process.exit(1);
  }
}
