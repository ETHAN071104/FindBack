# UM FindBack

AI-Powered Campus Lost & Found Recovery System for Universiti Malaya (UM) — built with a **pure Java 17 backend** (zero external libraries, zero Java Collections Framework) and a **mobile-first Low-Poly 3D web interface** with PWA fullscreen / Add-to-Home-Screen support.

## Quick Preview on Phone (GitHub Pages)
1. Open repository **Settings → Pages** on GitHub.
2. Under **Build and deployment → Source**, choose **Deploy from a branch**, select `main` and folder `/docs`, then click **Save**.
3. Open `https://ethan071104.github.io/FindBack/` on your phone and follow the prompt to **Add to Home Screen** or enter **Fullscreen** mode.

> Note: On static GitHub Pages, the UI automatically runs in demo preview mode with seeded UM campus items and local smart search. For live multi-user persistence and Gemini Vision API calls, deploy the Java container below.

## Full Backend Deployment (Render / Railway / Fly.io)
This repo includes a ready-to-deploy `Dockerfile`:
- **Port**: automatically reads the `PORT` environment variable (defaults to `8080`).
- **Optional AI Key**: set environment variable `GEMINI_API_KEY` (and optional `GEMINI_MODEL=gemini-2.5-flash`) to enable live Gemini search & photo vision auto-fill.

## Run Locally (JDK 17+)
```bash
mkdir -p out
javac -d out $(find src -name "*.java")
java -cp out com.um.findback.Main --server-only --port=8080
```
Open `http://localhost:8080/`.
