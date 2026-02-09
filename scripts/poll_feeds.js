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
const trimmed = SERVICE_ACCOUNT_INPUT.trim();
if (trimmed.startsWith("{")) {
  serviceAccount = JSON.parse(trimmed);
} else {
  try {
    const decoded = Buffer.from(trimmed, "base64").toString("utf8");
    if (decoded.trim().startsWith("{")) {
      serviceAccount = JSON.parse(decoded);
    } else {
      serviceAccount = JSON.parse(fs.readFileSync(trimmed, "utf8"));
    }
  } catch {
    serviceAccount = JSON.parse(fs.readFileSync(trimmed, "utf8"));
  }
}

if (!serviceAccount.project_id) {
  console.error("Service account JSON missing project_id. Ensure the secret is the full service account JSON, not google-services.json.");
  process.exit(1);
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

const MAX_PER_RUN = Number(process.env.MAX_PER_RUN || 5);
const MAX_PER_FEED = Number(process.env.MAX_PER_FEED || 3);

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
    item.contentSnippet || "",
    item.pubDate || "",
    item.isoDate || ""
  ].join("|");
  return crypto.createHash("sha256").update(key).digest("hex");
}

function extractExDate(text) {
  const regex = /(ex[-\s]*date|x[-\s]*date|xd)\s*[:\-]?\s*([0-9]{1,2}[-/][0-9]{1,2}[-/][0-9]{2,4}|[0-9]{1,2}\s+[A-Za-z]{3,9}\s+[0-9]{2,4})/i;
  const match = regex.exec(text || "");
  return match ? match[2].trim() : "";
}

function extractRecordDate(text) {
  const regex = /record\s*date\s*[:\-]?\s*([0-9]{1,2}[-/][0-9]{1,2}[-/][0-9]{2,4}|[0-9]{1,2}\s+[A-Za-z]{3,9}\s+[0-9]{2,4})/i;
  const match = regex.exec(text || "");
  return match ? match[1].trim() : "";
}

function extractDividendPerShare(text) {
  const regex = /dividend\s*[-:]?\s*(rs\.?\s*[0-9]+(?:\.[0-9]+)?\s*(?:per\s*share)?)/i;
  const match = regex.exec(text || "");
  return match ? match[1].replace(/\s+/g, " ").trim() : "";
}

function extractFaceValue(text) {
  const regex = /face\s*value\s*[:\-]?\s*([0-9]+)/i;
  const match = regex.exec(text || "");
  return match ? match[1].trim() : "";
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

async function sendNotification(id, title, source, link, publishedAt, type, dividendCategory, exDate, recordDate, dividendPerShare, faceValue, description) {
  await admin.messaging().send({
    topic: "corporate_actions",
    notification: { title, body: source },
    data: {
      id,
      title,
      source,
      link: link || "",
      publishedAt: publishedAt || "",
      type,
      dividendCategory,
      exDate: exDate || "",
      recordDate: recordDate || "",
      dividendPerShare: dividendPerShare || "",
      faceValue: faceValue || "",
      description: description || ""
    }
  });
}

async function run() {
  const feeds = loadFeeds();
  const seen = loadSeen();
  let newCount = 0;

  for (const feed of feeds) {
    if (!feed.url) continue;
    if (newCount >= MAX_PER_RUN) break;
    try {
      const xml = await fetchFeed(feed.url);
      const parsed = await parser.parseString(xml);
      let feedCount = 0;
      for (const item of parsed.items || []) {
        if (feedCount >= MAX_PER_FEED || newCount >= MAX_PER_RUN) break;
        const titleText = (item.title || "").toLowerCase();
        const snippetText = (item.contentSnippet || item.content || "").toLowerCase();
        const combined = `${titleText} ${snippetText}`;
        let type = "OTHER";
        if (combined.includes("dividend")) type = "DIVIDEND";
        if (combined.includes("bonus")) type = "BONUS";
        if (combined.includes("split")) type = "SPLIT";
        if (type === "OTHER") continue;

        const id = stableId(feed.name, item);
        if (seen.has(id)) continue;
        seen.add(id);
        newCount += 1;
        feedCount += 1;

        const title = item.title || "Corporate Action";
        const source = feed.name || "Corporate Action";
        const publishedAt = item.isoDate || item.pubDate || "";
        const description = item.contentSnippet || item.content || "";
        const combinedText = `${item.title || ""} ${description}`;
        const exDate = extractExDate(combinedText);
        const recordDate = extractRecordDate(combinedText);
        const dividendPerShare = extractDividendPerShare(combinedText);
        const faceValue = extractFaceValue(combinedText);

        let dividendCategory = "";
        if (type === "DIVIDEND") {
          if (exDate || recordDate || dividendPerShare) {
            dividendCategory = "DIVIDEND_DETAILED";
          } else {
            dividendCategory = "DIVIDEND_NEWS";
          }
        }

        // Notifications only for detailed dividends.
        if (type !== "DIVIDEND" || dividendCategory !== "DIVIDEND_DETAILED") {
          continue;
        }

        await sendNotification(
          id,
          title,
          source,
          item.link || "",
          publishedAt,
          type,
          dividendCategory,
          exDate,
          recordDate,
          dividendPerShare,
          faceValue,
          description
        );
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
