# Senko Companion v3 prototype clip inventory

Prototype: `senko-companion-prototype` v0.1.0; canvas 320x320; 
62 clips, 62 passed integrity validation.

> Art status: Original procedural prototype, AI-assisted. License notice: Original generated prototype; verify third-party character rights before public distribution

The prototype is a technical reference, not production Senko-san artwork. `required_frames` is the count declared by the source manifest; `decoded_frames` is independently decoded. The software-rig column records engine support separately from baked clips.

| ID | Clip / purpose | Declared / decoded / unique frames | Alpha | Loop | Runtime route | Result |
|---|---|---:|:---:|:---:|---|---|
| `idle` | Idle — Calm default loop | 80 / 80 / 80 | yes | True | direct v1: Idle | PASS |
| `neutral` | Neutral — Neutral expression loop | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `sit` | Sit — Seated pose loop | 80 / 80 / 80 | yes | True | direct v1: Sit | PASS |
| `lie` | Lie down — Resting pose loop | 80 / 80 / 80 | yes | True | not selected by current CharacterPose mapping | PASS |
| `sleep` | Sleep — Sleeping loop | 80 / 80 / 80 | yes | True | direct v1: Sleep | PASS |
| `stand` | Stand — Standing pose loop | 50 / 50 / 50 | yes | True | not selected by current CharacterPose mapping | PASS |
| `wake` | Wake — Wake-up transition | 56 / 56 / 56 | yes | False | not selected by current CharacterPose mapping | PASS |
| `walk_left` | Walk left — Leftward walk loop | 40 / 40 / 40 | yes | True | not selected by current CharacterPose mapping | PASS |
| `walk_right` | Walk right — Rightward walk loop | 40 / 40 / 40 | yes | True | direct v1: Walk | PASS |
| `run_left` | Run left — Leftward run loop | 32 / 32 / 32 | yes | True | not selected by current CharacterPose mapping | PASS |
| `run_right` | Run right — Rightward run loop | 32 / 32 / 32 | yes | True | not selected by current CharacterPose mapping | PASS |
| `jump` | Jump — Jump transition | 44 / 44 / 44 | yes | False | direct v1: Jump | PASS |
| `appear` | Appear — Entrance transition | 44 / 44 / 44 | yes | False | not selected by current CharacterPose mapping | PASS |
| `disappear` | Disappear — Exit transition | 40 / 40 / 40 | yes | False | not selected by current CharacterPose mapping | PASS |
| `listen` | Listen — Listening loop | 60 / 60 / 60 | yes | True | direct v1: Listen | PASS |
| `talk` | Talk — Speaking loop | 60 / 60 / 60 | yes | True | direct v1: Speak | PASS |
| `silent` | Silent — Quiet communication loop | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `think` | Think — Thinking loop | 64 / 64 / 64 | yes | True | direct v1: Think | PASS |
| `idea` | Idea — Idea reaction | 52 / 52 / 52 | yes | False | not selected by current CharacterPose mapping | PASS |
| `work` | Work — Working loop | 60 / 60 / 60 | yes | True | layered renderer alias only: Write | PASS |
| `type` | Type — Typing loop | 48 / 48 / 48 | yes | True | layered renderer alias only: Write | PASS |
| `read` | Read — Reading loop | 64 / 64 / 64 | yes | True | direct v1: Read | PASS |
| `write` | Write — Writing loop | 56 / 56 / 56 | yes | True | direct v1: Write | PASS |
| `review` | Review — Reviewing work loop | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `search` | Search — Searching reaction loop | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `open` | Open — Opening action | 40 / 40 / 40 | yes | False | not selected by current CharacterPose mapping | PASS |
| `close` | Close — Closing action | 40 / 40 / 40 | yes | False | not selected by current CharacterPose mapping | PASS |
| `press` | Press — Pressing action | 40 / 40 / 40 | yes | False | not selected by current CharacterPose mapping | PASS |
| `point` | Point — Pointing gesture | 44 / 44 / 44 | yes | False | not selected by current CharacterPose mapping | PASS |
| `drag` | Drag — Drag interaction loop | 48 / 48 / 48 | yes | False | not selected by current CharacterPose mapping | PASS |
| `wave` | Wave — Waving gesture | 60 / 60 / 60 | yes | False | not selected by current CharacterPose mapping | PASS |
| `greet` | Greet — Greeting reaction | 60 / 60 / 60 | yes | False | not selected by current CharacterPose mapping | PASS |
| `goodbye` | Goodbye — Farewell reaction | 60 / 60 / 60 | yes | False | not selected by current CharacterPose mapping | PASS |
| `smile` | Smile — Smile expression loop | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `laugh` | Laugh — Laughing loop | 52 / 52 / 52 | yes | False | direct v1: Laugh | PASS |
| `happy` | Happy — Happiness expression loop | 52 / 52 / 52 | yes | False | not selected by current CharacterPose mapping | PASS |
| `proud` | Proud — Pride expression loop | 52 / 52 / 52 | yes | False | not selected by current CharacterPose mapping | PASS |
| `excited` | Excited — Excitement reaction | 44 / 44 / 44 | yes | False | not selected by current CharacterPose mapping | PASS |
| `sad` | Sad — Sadness expression loop | 64 / 64 / 64 | yes | True | direct v1: Cry | PASS |
| `pout` | Pout — Mild displeasure loop | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `angry` | Angry — Anger expression loop | 52 / 52 / 52 | yes | False | not selected by current CharacterPose mapping | PASS |
| `afraid` | Afraid — Fear reaction | 56 / 56 / 56 | yes | True | not selected by current CharacterPose mapping | PASS |
| `surprised` | Surprised — Surprise reaction | 44 / 44 / 44 | yes | False | not selected by current CharacterPose mapping | PASS |
| `embarrassed` | Embarrassed — Embarrassment loop | 60 / 60 / 60 | yes | False | not selected by current CharacterPose mapping | PASS |
| `love` | Love — Affection reaction | 60 / 60 / 60 | yes | False | not selected by current CharacterPose mapping | PASS |
| `hug` | Hug — Hugging gesture | 64 / 64 / 64 | yes | False | not selected by current CharacterPose mapping | PASS |
| `kiss` | Kiss — Kissing gesture | 56 / 56 / 56 | yes | False | not selected by current CharacterPose mapping | PASS |
| `shout` | Shout — Shouting loop | 44 / 44 / 44 | yes | False | not selected by current CharacterPose mapping | PASS |
| `tired` | Tired — Tiredness expression loop | 64 / 64 / 64 | yes | True | not selected by current CharacterPose mapping | PASS |
| `sleepy` | Sleepy — Drowsiness loop | 64 / 64 / 64 | yes | True | not selected by current CharacterPose mapping | PASS |
| `bored` | Bored — Boredom expression loop | 64 / 64 / 64 | yes | True | not selected by current CharacterPose mapping | PASS |
| `curious` | Curious — Curiosity expression loop | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `tea` | Tea — Tea-drinking action loop | 72 / 72 / 72 | yes | True | not selected by current CharacterPose mapping | PASS |
| `success` | Success — Successful completion reaction | 56 / 56 / 56 | yes | False | not selected by current CharacterPose mapping | PASS |
| `error` | Error — Error reaction | 56 / 56 / 56 | yes | False | direct v1: Error | PASS |
| `confirm` | Confirm — Confirmation reaction | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `paused` | Paused — Paused status loop | 64 / 64 / 64 | yes | True | not selected by current CharacterPose mapping | PASS |
| `cancel` | Cancel — Cancellation reaction | 44 / 44 / 44 | yes | False | not selected by current CharacterPose mapping | PASS |
| `low_battery` | Low battery — Low battery warning reaction | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `offline` | Offline — Offline status loop | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `hot` | Hot — High temperature warning reaction | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |
| `charging` | Charging — Charging status loop | 60 / 60 / 60 | yes | True | not selected by current CharacterPose mapping | PASS |

## Validation errors

None.
