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
| `export.py` | Writes the files for the app and a few scenes for its test |

The voices come from [Piper](https://github.com/rhasspy/piper): LibriTTS-R (CC BY 4.0), CMU Arctic and VCTK for teaching. L2-Arctic, Semaine and Kokoro are only used to test.
No recording of anybody who uses Kish is in here. All of it is made speech, so how well it does with real rooms, real people and television is something only wearing it shows.
