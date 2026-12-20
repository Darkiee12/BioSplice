# BioSplice UI & UX Guidelines

## Labels & Hover Tooltips

Keep every GUI label, bar counter, and hover tooltip minimal, scannable, and strictly scoped to what the control represents.

### What SHOULD Be Displayed
- **Resource Bars**: Icon + numeric counter inside the bar (e.g., `197/206`, `100/100`, `0/4`, `4000/4000 mL`).
- **Resource Bar Tooltips**: Only the resource name itself (e.g., `Bones`, `Tissue`, `Blood`, `Saline`).
- **Action Buttons**: Short verb label (`Preview`, `Replicate`, `Lyse`, `Spin`). Only show a single short reason tooltip when disabled.
- **Profile Inputs**: Fetching a new Mojang player profile automatically updates the Subject Name input box to that player's canonical name so the preview, subject label, and output vials never drift out of sync.

### What MUST NOT Be Displayed
- **No item-yield or recipe breakdowns in bar tooltips**: Never append parenthetical conversion math or ingredient lists such as `(Bone +1, Bone Block +3, Skull +16)` or `(4.0 / 4.0 L)` to labels or tooltips. Recipe and yield details belong in the Lab Manual (`LabManualScreen`) and `docs/blocks.md`, never in machine HUDs.
- **No duplicate counters**: If the bar already displays `197/206` or `4000/4000 mL`, do not repeat those numbers or unit conversions in the hover tooltip.
- **No multi-clause explanations on compact controls**: Keep status text concise and single-purpose so tooltips never obscure adjacent input fields or buttons.

## Type-Driven State Rules (UI & Machine Integrity)
- Machine lifecycles must be modeled as Java 25 `sealed interface` state machines (e.g., `CloneVatState`: `AcceptingInput`, `Synthesizing`, `Suspended`, `Lysing`) so mutually exclusive data cannot coexist.
- Resource counters (`bones`, `meatUnits`, `bloodSamples`, `waterBuckets`) exist **only** on `AcceptingInput`. Occupied states (`Synthesizing`, `Suspended`, `Lysing`) reject all resource imports at the type level until lysis completes and returns to `AcceptingInput`.
