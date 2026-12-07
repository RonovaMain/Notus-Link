<div align="center">
  <img src="docs/icon-512.png" alt="Notus Link Logo" width="120" height="120">

  # Notus Link

  **Native Android client for [Notus](https://github.com/RonovaMain/Notus) — talk to your local LLMs over Wi-Fi**

  *Version 0.2.4 • Author: [Ronova](https://github.com/RonovaMain)*

  [English](README.md) • [Русский](README_RU.md)
</div>

---

Your language models stay on your own computer while your phone connects to them directly over the local network. Notus Link is a full-featured native app rather than a web wrapper.

## Features

- **Direct Local Connection** — connects directly to Notus on your PC ("Remote & API") using an address and access key, with support for multiple servers and automatic status checks.
- **QR pairing** — scan the code on the *Remote & API* page of Notus (or tap a `notuslink://` link): address, key and the certificate fingerprint arrive together.
- **Auto-Discovery** — finds Notus on your Wi-Fi without knowing the port (UDP broadcast, Notus 0.6.4+); older versions are found by scanning the subnet.
- **End-to-end encryption** — messages, images and files travel over TLS. The phone pins the certificate fingerprint (like an SSH host key), so nobody on the Wi-Fi can pose as your PC. Servers without encryption are clearly marked, with a one-tap «Encrypt».
- **Background generation** — the PC keeps writing the answer even if the phone sleeps or loses Wi-Fi; the app reconnects by itself and a notification tells you when the answer is ready.
- **Offline Chat Storage** — chats are saved locally on your phone (one file per chat). You can read, search, and share them anytime, even when your PC is off.
- **Rich Chat Experience** — real-time streaming responses, full Markdown rendering (tables, lists, code blocks with a copy button), **LaTeX formulas** (inline `$x^2$` and display `$$…$$`, fractions, roots, matrices — the same typesetting as desktop Notus), collapsible "thinking" blocks, generation speed (tokens/s), and Stop / Regenerate controls.
- **Full Model Control** — switch, load, or unload models on your PC right from your phone. Supports Notus assistants, thinking mode, temperature, Top-P, max tokens, and custom system prompts.
- **Attachments** — send images (automatically resized for the model) and text files.
- **Customization** — 12 themes matching desktop Notus (Navy, Graphite, Ash, AMOLED, Ocean, Forest, Rose, Aurora, Violet Night, Cloud, Cream, Light) plus 11 accent colors.
- **Privacy First** — zero analytics, zero cloud backups. The app communicates strictly with the servers you add.
- **Bilingual** — supports English and Russian (follows system settings or per-app language on Android 13+).

## Quick Start

1. **On your PC:** Open Notus (0.6.5+) → **Remote & API**, enable sharing on your local network, and set an access key (recommended). A QR code appears.
2. **On your phone:** Open Notus Link → **Servers** → **Scan QR code**. (Or tap **Find Notus on this Wi-Fi**, or add an address like `192.168.1.20:8080` and the key by hand: the app then asks you to confirm the certificate fingerprint.)
3. **Start chatting:** Open a chat and send a message. If no model is loaded yet, select one in the top bar and tap **Load**.

> **Note:** with Notus 0.6.5+ everything is encrypted (TLS). Older Notus versions speak plain HTTP inside your local network; the app marks such servers. Do not expose the server port to the public internet.
