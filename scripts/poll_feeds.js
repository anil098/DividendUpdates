import fs from "fs";
import path from "path";
import crypto from "crypto";
import fetch from "node-fetch";
import Parser from "rss-parser";
import admin from "firebase-admin";

const ROOT = process.cwd();
const FEEDS_PATH = path.join(ROOT, "feeds.json");
const SEEN_PATH = path.join(ROOT, "data", "seen.json");
const SERVICE_ACCOUNT_INPUT = process.env.FIREBASE_SERVICE_ACCOUNT;

if (!SERVICE_ACCOUNT_INPUT) {
  console.error("FIREBASE_SERVICE_ACCOUNT env var is required.");
  process.exit(1);
}

let serviceAccount;
if (SERVICE_ACCOUNT_INPUT.trim().startsWith("{")) {
  serviceAccount = JSON.parse(SERVICE_ACCOUNT_INPUT);
} else {
  serviceAccount = JSON.parse(fs.readFileSync(SERVICE_ACCOUNT_INPUT, "utf8"));
}
admin.initializeApp({
  credential: admin.credential.cert(serviceAccount)
});

const parser = new Parser({
  customFields: {
    item: [
      ["guid", "guid"],
      ["id", "id"]
    ]
  }
});

function loadFeeds() {
  const raw = fs.readFileSync(FEEDS_PATH, "utf8");
  return JSON.parse(raw);
}

function loadSeen() {
  try {
    const raw = fs.readFileSync(SEEN_PATH, "utf8");
    return new Set(JSON.parse(raw));
  } catch {
    return new Set();
  }
}

function saveSeen(seen) {
  fs.mkdirSync(path.dirname(SEEN_PATH), { recursive: true });
  fs.writeFileSync(SEEN_PATH, JSON.stringify(Array.from(seen)));
}

function stableId(feedName, item) {
  const key = [
    feedName,
    item.guid || "",
    item.id || "",
    item.link || "",
    item.title || "",
    item.pubDate || "",
    item.isoDate || ""
  ].join("|");
  return crypto.createHash("sha256").update(key).digest("hex");
}

async function fetchFeed(url) {
  const response = await fetch(url, {
    headers: {
      "User-Agent":
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
      Accept: "application/rss+xml, application/xml;q=0.9, text/xml;q=0.8, */*;q=0.5",
      "Accept-Language": "en-US,en;q=0.9",
      Connection: "keep-alive"
    },
    redirect: "follow",
    timeout: 20000
  });
  if (!response.ok) {
    throw new Error(`HTTP ${response.status} ${response.statusText}`);
  }
  return response.text();
}

async function sendNotification(title, body, link) {
  await admin.messaging().send({
    topic: "corporate_actions",
    notification: { title, body },
    data: {
      source: body,
      link: link || ""
    }
  });
}

async function run() {
  const feeds = loadFeeds();
  const seen = loadSeen();
  let newCount = 0;

  for (const feed of feeds) {
    if (!feed.url) continue;
    try {
      const xml = await fetchFeed(feed.url);
      const parsed = await parser.parseString(xml);
      for (const item of parsed.items || []) {
        const id = stableId(feed.name, item);
        if (seen.has(id)) continue;
        seen.add(id);
        newCount += 1;

        const title = item.title || "Corporate Action";
        const body = feed.name || "Corporate Action";
        await sendNotification(title, body, item.link || "");
      }
    } catch (err) {
      console.error(`Feed failed: ${feed.name}`, err);
    }
  }

  saveSeen(seen);
  console.log(`New items sent: ${newCount}`);
}

run().catch((err) => {
  console.error("Fatal error:", err);
  process.exit(1);
});
