# CRAKA AI Voice Engine

The assistant can select Senko-san, JARVIS, FRIDAY, Standard and Custom profiles. Their speaking styles and local speaker choices are app presets. Russian and English use independently saved Supertonic speaker selections. Automatic reply-language detection uses the dominant script and falls back to the selected language when the reply is ambiguous.

The Voice Engine reuses the existing Sherpa-ONNX Supertonic runtime and hash-checked download manager. Voice generation runs on device. Android playback is available with installed offline voices if the local model is missing or the device budget disallows it. Preview and Stop use the assistant's normal playback path. The current preset sounds must be evaluated before selecting the final original character timbre.

An x86-64 Android emulator reproduced a crash inside the ARM64 ONNX Runtime library under ABI translation. The assistant checks the device's primary ABI before selecting that library. The physical ARM64 synthesis check remains open.

## Engine evidence

| Candidate | Verified upstream information |
| --- | --- |
| Supertonic 3 via Sherpa-ONNX | Russian and English supported. Reuses CRAKA's existing int8 integration. The [upstream model](https://huggingface.co/Supertone/supertonic-3) lists OpenRAIL-M. |
| Piper | Local TTS with separate engine and voice licenses. Consult the [project licensing notes](https://github.com/OHF-Voice/piper1-gpl/blob/main/docs/LICENSING.md) and each exact model card before reuse. |
| Kokoro-82M | English candidate under the upstream Apache 2.0 model license. The [voice catalog](https://huggingface.co/hexgrad/Kokoro-82M/blob/main/VOICES.md) has no Russian voices. |

## Remaining release criteria

The foreground conversation control starts an opt-in local session. The assistant processes each completed utterance through the existing command and inference routes and opens the microphone again after playback. Dictate interrupts current playback by touch. Stop closes the session, and exact Russian or English stop commands work during a listening turn. Backgrounding closes the microphone and cancels work submitted by the automatic turn. Recent local model exchanges stay in activity memory and are omitted from remote requests.

Compare intelligibility, latency, speaker load, thermal behavior and memory with real Russian and English audio on S24 Ultra. Verify the foreground dialogue lifecycle. Complete custom model import, editable saved profiles and pronunciation, tuning, optional cloud TTS with explicit consent, supervised wake phrase activation, hands-free interruption, agent result speech and audio-linked animation.
