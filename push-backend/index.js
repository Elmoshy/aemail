const express = require("express");
const admin = require("firebase-admin");

/**
 * Free-tier Gmail Pub/Sub -> High-Priority FCM Push Bridge.
 * Deploy on Google Cloud Run / Functions (or any tiny Node server).
 *
 * Environment variables required:
 *   - GOOGLE_APPLICATION_CREDENTIALS (Firebase Admin service account JSON)
 *   - FCM_DEVICE_TOKEN (your phone's LiteMail FCM token)
 *   - PORT (optional, defaults to 8080)
 */
admin.initializeApp();

const app = express();
app.use(express.json());

// Receives push notifications from Google Cloud Pub/Sub subscribed to Gmail users.watch()
app.post("/pubsub", async (req, res) => {
  try {
    const pubsubMessage = req.body?.message;
    if (!pubsubMessage?.data) {
      return res.status(400).send("Missing Pub/Sub message data");
    }

    const decoded = JSON.parse(
      Buffer.from(pubsubMessage.data, "base64").toString("utf8")
    );
    const deviceToken = process.env.FCM_DEVICE_TOKEN;
    if (!deviceToken) {
      console.error("FCM_DEVICE_TOKEN not configured");
      return res.status(500).send("Server not configured");
    }

    // Wake up LiteMail briefly with a high-priority data message (zero background polling!)
    await admin.messaging().send({
      token: deviceToken,
      android: {
        priority: "high",
        ttl: 60 * 1000,
      },
      data: {
        type: "new_mail",
        emailAddress: String(decoded.emailAddress || ""),
        historyId: String(decoded.historyId || ""),
      },
    });

    res.status(204).send();
  } catch (err) {
    console.error("Failed to forward Gmail push to FCM:", err);
    res.status(500).send("Error forwarding push");
  }
});

app.get("/health", (_req, res) => res.send("ok"));

const port = process.env.PORT || 8080;
app.listen(port, () => {
  console.log(`LiteMail push bridge listening on port ${port}`);
});
