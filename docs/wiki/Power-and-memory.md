# Power and memory

| What | When | Cost |
|---|---|---|
| App start | always | Nothing created up front; database, Readium and Codex start on first use |
| Library | open | One SQLite query; covers are small WebP files |
| Reader | open book | Readium WebView; name marks computed once per chapter on a background thread |
| Position tracking | page settles | One small script call, debounced 400 ms |
| Model | only while processing or writing a description | mmap'd GGUF, about 2.5 GB virtual for 4B (pages shared with the file cache), unloaded after 20 s idle |
| Processing | background, a few chapters ahead | Half the CPU cores (2–4 threads), one chapter per job, stops on low battery |

Native code is built for `arm64-v8a` with dot-product and FP16 instructions, and `x86_64` for emulators. Shared
libraries are 16 KB page aligned for Android 15+.
