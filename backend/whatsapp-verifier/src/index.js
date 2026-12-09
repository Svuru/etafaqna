import { verifyFirebaseIdToken } from "./firebaseAuth.js";
import { FirestoreRestStore } from "./firestoreStore.js";
import { handleRequest } from "./handler.js";

export default {
  async fetch(request, env) {
    const store = new FirestoreRestStore({
      projectId: env.FIREBASE_PROJECT_ID,
      databaseId: env.FIREBASE_DATABASE_ID,
      clientEmail: env.FIREBASE_CLIENT_EMAIL,
      privateKey: env.FIREBASE_PRIVATE_KEY
    });

    return handleRequest(request, env, {
      store,
      verifyIdToken: verifyFirebaseIdToken,
      now: () => Date.now()
    });
  }
};
