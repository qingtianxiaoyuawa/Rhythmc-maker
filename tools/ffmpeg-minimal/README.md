# ffmpeg-minimal

Reproducible recipe for the bundled Windows `ffprobe.exe`, used for chart audio
metadata and BPM analysis. Playback uses the in-process Java Sound engine.

| Binary | Before | After |
|---|---:|---:|
| `ffprobe.exe` (6.1.1, gyan "essentials", 82.7 MB) | 82.7 MB | **2.3 MB** |

## Why

Rhythmc maker uses ffprobe to read audio duration (`-show_entries
format=duration`) and run the onset / spectral-flux filter chain used by
`BpmDetector` (`amovie → aresample → asetnsamples → highpass/bandpass →
aspectralstats`). Playback uses the in-process Java Sound engine.

Neither touches video. The previous builds shipped every video codec/accelerator
(x264, x265, aom, vpx, nvenc, cuda, libvmaf ...). The minimal build keeps only
the required analysis features.

## Requirements

- Linux or WSL with `mingw-w64` (`x86_64-w64-mingw32-gcc`), `make`, `nasm`,
  `pkg-config`, `wget`/`curl`, `zstd`.
- FFmpeg source and the SDL2 mingw package are fetched by the script.

## Build

```sh
bash tools/ffmpeg-minimal/build.sh
```

Outputs `./out/ffprobe.exe`. Copy it to:

```
src/main/resources/rhythmc_maker/native/windows-x86_64/
```

## Verify

1. `bash tools/ffmpeg-minimal/gen_samples.sh` — makes a 120 BPM click track in
   every supported format (wav/mp3/flac/ogg/m4a/aac).
2. `python verify.py <reference_ffprobe> <candidate_ffprobe> <sample_dir>` —
   every format × every filter must be byte-identical (duration + flux CSV).
3. Playback decoding uses bundled Java Sound SPI codecs and the in-process audio
   engine; verify playback separately in-game.

## Feature set (why these flags)

| Group | Enabled |
|---|---|
| protocols | `file`, `pipe` |
| demuxers | `lavfi`, `mov`, `mp3`, `flac`, `ogg`, `wav`, `aac`, `matroska` |
| decoders | `mp3`, `mp3float`, `flac`, `vorbis`, `opus`, `aac`, `alac`, pcm (`s16le`,`s24le`,`s32le`,`u8`,`f32le`,`f64le`) |
| parsers | `mpegaudio`, `flac`, `vorbis`, `opus`, `aac` |
| filters | `movie`/`amovie`, `aresample`, `asetrate`, `asetnsamples`, `anull`, `highpass`, `bandpass`, `aspectralstats`, `volume`, `aformat`, `format`, `copy`, `afifo`, `abuffer`, `abuffersink` |
| programs | `ffprobe` |

Notes:
- `--enable-avdevice --enable-indev=lavfi` is required: `-f lavfi -i ...` resolves
  through the avdevice `lavfi` input device.
