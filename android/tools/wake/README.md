# How "Hey Kish" was taught

Kish hears its name with three small networks on the phone. The first two are [openWakeWord](https://github.com/dscripka/openWakeWord)'s (Apache 2.0) and turn sound into
96 numbers every 80 ms. The third is Kish's own, `res/raw/wake_kish.bin`: it looks at the last second of those numbers. These scripts made it.

| | |
|---|---|
| `gen.py` | Speaks "Hey Kish" thousands of times in hundreds of voices, and everything that sounds a bit like it: Hey Chris, Hey kids, okay cash |
| `robots.py`, `noises.py` | The robot voice of the tests, and sounds nobody makes with their mouth |
| `feat.py` | Puts each one in a room with noise, other people and old Bluetooth, and turns it into the 96 numbers, exactly as the phone does |
| `train.py` | Trains the third network, on a laptop's processor, in a few minutes, and prints how often it hears its name and what else wakes it |
| `compare.py` | The same scenes for this model and for the speech model Kish used alone before |
| `real.py` | How often the model would wake in 15 hours of real speech, music and noise that it wasn't taught with |
| `export.py` | Writes the files for the app and a few scenes for its test |

The voices come from [Piper](https://github.com/rhasspy/piper): LibriTTS-R (CC BY 4.0), CMU Arctic and VCTK for teaching. L2-Arctic, Semaine and Kokoro are only used to test.
No recording of anybody who uses Kish is in here. 
Made speech alone wasn't enough: other people really talking, Hindi most of all, woke it too often. So what must *not* wake it now has real recordings in it too:
[LibriSpeech](https://www.openslr.org/12) (English, CC BY 4.0), [FLEURS](https://huggingface.co/datasets/google/fleurs) (Kannada, Hindi, Telugu and English, CC BY 4.0) and
[MUSAN](https://www.openslr.org/17) (music and noise). Part of it was kept out of the teaching to measure with. In those 15 hours of sound without a pause, the network alone would have woken
2.3 times an hour before and 0.9 times an hour now. "Hey Kish" itself is still made speech, so only wearing it shows how well it hears you in a real room.
