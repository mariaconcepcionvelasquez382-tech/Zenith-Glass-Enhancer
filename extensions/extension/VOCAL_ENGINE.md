# Vocal separation engine

- Runtime: Microsoft ONNX Runtime for Android, version 1.32.0 (MIT).
- Model: HT-Demucs FP16 ONNX from ipsilondev/htdemucs-onnx (MIT).
- Model source: https://huggingface.co/ipsilondev/htdemucs-onnx
- Architecture/original model: Meta AI Research / Demucs, MIT.
- Model file is downloaded on demand into app-private storage; it is not committed to this repository.

The model expects stereo 44.1 kHz chunks of 343,980 samples (about 7.8 seconds).
This is a batch separator, not a low-latency real-time audio effect. The current engine
class is a runtime foundation and is not yet wired into Zenith's playback DSP or player UI.
