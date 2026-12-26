# HexTalk

**100% offline, AMOLED neon voice-to-text dictation for Android.**  
Zero subscriptions. Zero cloud uploads. Your voice never leaves your phone.

## Features
- **Multi-Engine Offline Speech**
  - **English Default:** Moonshine Medium Streaming (~245 MB, low-RAM real-time streaming)
  - **Legendary Tier:** NVIDIA Parakeet-TDT 0.6B v2 `INT8` (~661 MB download, ~1.5–2 GB RAM, 95–97% offline accuracy)
  - **Ultimate Tier:** NVIDIA Parakeet-TDT 0.6B v2 `FP32` (~2.4 GB download, ~4–5 GB RAM — targeted at 16–24 GB RAM gaming phones & PCs)
  - **Multi-Language (Vosk):** Hindi, Spanish, French, German, and Japanese (~39–48 MB each, optional download with accuracy warning)
- **Dual Decode Modes (Parakeet)**
  - **RAM Mode (10 GB+ RAM minimum):** Buffers audio directly in RAM for fastest decoding.
  - **Disk-Chunk Mode (6 GB bare min / 8 GB+ recommended):** Streams raw audio to storage and decodes in 25-second chunks to keep RAM flat, auto-deleting temp files when done.
  - *Note: Short sentences transcribe easily; very long multi-minute clips on lower-RAM phones may cut off or lose data.*
- **Floating Pill & System-Wide Auto-Insert:** Draggable AMOLED overlay pill that works over any app and automatically saves dictated text to History.
- **Smart Local Cleanup:** 479k English dictionary (`words_alpha.txt`), toggleable **Tech / Author / Engineering** domain packs, custom voice macros, spoken punctuation (`comma`, `period`, `question mark`, `new line`), `backspace`, `undo last`, and filler removal.
- **Crash-Proof Drafts & History:** Auto-saves every sentence locally with copy, share, delete, and `.txt` export.
- **AMOLED Dark UI:** Pure `#000000` black interface with rotating multi-color neon outlines.

## Setup (Android 13+)
Because sideloaded APKs trigger Android's security lock on Accessibility, enable permissions in this order once:
1. Open `☰ Menu` → **Setup & Permissions** → **App Info** → tap `⋮` (top right) → **Allow restricted settings**.
2. Open **Accessibility Settings** → scroll to **HexTalk** → toggle **ON**.
3. Open **Display over other apps** → allow **HexTalk** for the floating pill.

## Credits & Open-Source Licenses
- **NVIDIA Parakeet-TDT 0.6B v2** — [NVIDIA](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v2) (`CC-BY-4.0`)
- **Sherpa-ONNX** — [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (`Apache-2.0`)
- **Moonshine Voice** — [moonshine-ai/moonshine](https://github.com/moonshine-ai/moonshine) (`MIT`)
- **Vosk Android** — [alphacep/vosk-android-demo](https://github.com/alphacep/vosk-android-demo) (`Apache-2.0`)
- **English Dictionary** — [dwyl/english-words](https://github.com/dwyl/english-words) (`The Unlicense`)
