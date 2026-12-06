<div align="center">
  <img src="docs/icon-512.png" alt="Notus Link Logo" width="120" height="120">

  # Notus Link

  **Native Android client for [Notus](https://github.com/RonovaMain/Notus) — talk to your local LLMs over Wi-Fi**

  *Version 0.1.0 • Author: [Ronova](https://github.com/RonovaMain)*

  [English](README.md) • [Русский](README_RU.md)
</div>

---

Your language models stay on your own computer while your phone connects to them directly over the local network. Notus Link is a full-featured native app rather than a web wrapper.

## Features

- **Direct Local Connection** — connects directly to Notus on your PC ("Remote & API") using an address and access key, with support for multiple servers and automatic status checks.
- **Auto-Discovery** — scans your Wi-Fi network and adds your Notus server in two taps.
- **Offline Chat Storage** — chats are saved locally on your phone (one file per chat). You can read, search, and share them anytime, even when your PC is off.
- **Rich Chat Experience** — real-time streaming responses, full Markdown rendering (tables, lists, code blocks with a copy button), collapsible "thinking" blocks, generation speed (tokens/s), and Stop / Regenerate controls.
- **Full Model Control** — switch, load, or unload models on your PC right from your phone. Supports Notus assistants, thinking mode, temperature, Top-P, max tokens, and custom system prompts.
- **Attachments** — send images (automatically resized for the model) and text files.
- **Customization** — 12 themes matching desktop Notus (Navy, Graphite, Ash, AMOLED, Ocean, Forest, Rose, Aurora, Violet Night, Cloud, Cream, Light) plus 11 accent colors.
- **Privacy First** — zero analytics, zero cloud backups. The app communicates strictly with the servers you add.
- **Bilingual** — supports English and Russian (follows system settings or per-app language on Android 13+).

## Quick Start

1. **On your PC:** Open Notus → **Remote & API**, enable sharing on your local network, and set an access key (recommended).
2. **On your phone:** Open Notus Link, tap **Find Notus on this Wi-Fi** (or add the IP address like `192.168.1.20:8080` and key manually).
3. **Start chatting:** Open a chat and send a message. If no model is loaded yet, select one in the top bar and tap **Load**.

> **Note:** Notus communicates over plain HTTP within your local network. Do not expose the server port to the public internet.

## Planned Features

- LaTeX math formula rendering
- Background generation when the app is minimized or closed
- Quick pairing via QR code
