# Models

Codex on the phone uses **Gemini Nano** when Android offers it (built into some recent phones, nothing to
download), otherwise a downloaded model. To use a hosted model with your own API key instead, see
[AI providers](AI-providers.md).

Folio runs GGUF models with llama.cpp. The built-in catalog only lists models whose licence allows use in a
published app:

| Model | File | Licence |
|---|---|---|
| Qwen3 4B Instruct 2507, Q4_K_M | 2.5 GB | Apache-2.0 |
| Qwen3 1.7B, Q4_K_M | 1.1 GB | Apache-2.0 |

Folio recommends one based on the phone's memory. Downloads are Wi-Fi only and go through Android's download
manager.

**Your own model**: Settings → *Use a GGUF file from this phone*. Instruction-tuned models with a chat
template work best; 3–4B parameters at Q4 is the sweet spot. Check the model's licence yourself. For example
Qwen2.5 3B is under the Qwen Research licence (non-commercial).
