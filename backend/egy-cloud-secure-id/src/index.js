import { stagingPrivacyPage } from "./privacy.js";
import { createSecureIdHandler } from "./handler.js";
import { createFirestoreRestStore, createMemorySecureIdBackendStore } from "./firestoreStore.js";

let cachedPersistentStore = null;
let cachedKey = "";
const devMemoryStore = createMemorySecureIdBackendStore();

function resolveStore(env) {
  if (env.FIREBASE_PROJECT_ID && env.FIREBASE_CLIENT_EMAIL && env.FIREBASE_PRIVATE_KEY) {
    const dbId = env.FIREBASE_DATABASE_ID || "(default)";
    const cacheKey = `${env.FIREBASE_PROJECT_ID}|${dbId}|${env.FIREBASE_CLIENT_EMAIL}`;
    if (!cachedPersistentStore || cachedKey !== cacheKey) {
      cachedPersistentStore = createFirestoreRestStore({
        projectId: env.FIREBASE_PROJECT_ID,
        databaseId: dbId,
        clientEmail: env.FIREBASE_CLIENT_EMAIL,
        privateKeyPem: env.FIREBASE_PRIVATE_KEY
      });
      cachedKey = cacheKey;
    }
    return cachedPersistentStore;
  }
  if (env.ALLOW_IN_MEMORY_DEV_STORE === "true") {
    return devMemoryStore;
  }
  return null;
}

// Prevent staging from opening a store against known production bindings.
function isUnsafeStagingBinding(env) {
  if (env.ENVIRONMENT !== "staging") return false;
  return String(env.FIREBASE_PROJECT_ID || "").trim() === "gen-lang-client-0790708955" ||
    String(env.FIREBASE_DATABASE_ID || "").trim() === "ai-studio-android-etafaqna-1cf41f7b-a86d-4141-8bcb-ff47bd517e1b" ||
    String(env.ANDROID_PACKAGE_NAME || "").trim() !== "com.aistudio.etafaqna.rqmxkp.staging";
}

export default {
  async fetch(request, env = {}) {
    if (isUnsafeStagingBinding(env)) {
      return new Response(JSON.stringify({ error: "STAGING_ISOLATION_MISCONFIGURED" }), {
        status: 503,
        headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" }
      });
    }
    const url = new URL(request.url);
    const page = stagingPrivacyPage(request, env);
    if (page) return page;
    const store = resolveStore(env);
    if (!store) {
      if (request.method.toUpperCase() === "GET" && url.pathname === "/health") {
        return new Response(
          JSON.stringify({
            status: "misconfigured",
            error: "PERSISTENT_STORE_NOT_CONFIGURED",
            requiredSecrets: [
              "FIREBASE_PROJECT_ID",
              "FIREBASE_CLIENT_EMAIL",
              "FIREBASE_PRIVATE_KEY",
              "TOTP_ENCRYPTION_KEY"
            ]
          }),
          {
            status: 503,
            headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" }
          }
        );
      }
      return new Response(
        JSON.stringify({
          error: "WORKER_PERSISTENCE_NOT_CONFIGURED",
          detail: "Set FIREBASE_PROJECT_ID, FIREBASE_CLIENT_EMAIL, FIREBASE_PRIVATE_KEY, and TOTP_ENCRYPTION_KEY via wrangler secret put."
        }),
        {
          status: 503,
          headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" }
        }
      );
    }

    const handler = createSecureIdHandler({ store });
    return handler(request, env);
  }
};
