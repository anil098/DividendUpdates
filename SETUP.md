# Setup Checklist

1. Ensure Android Studio sync completes successfully.
2. Install Node.js (LTS) so `npm` is available.
3. Create a Firebase service account key and add it to GitHub Actions secrets
   as `FIREBASE_SERVICE_ACCOUNT`.
4. Push the repo to GitHub. The workflow runs every 10 minutes.
5. Open the app and allow notification permission (Android 13+).

Notes:
- Edit RSS feed URLs in `feeds.json` if needed.
- GitHub Actions runs the poller every 10 minutes using `scripts/poll_feeds.js`.
