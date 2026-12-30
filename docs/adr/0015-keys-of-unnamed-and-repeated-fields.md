---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Give a unique key to unnamed and repeated fields

## Context and Problem Statement

A field may have an empty name, a loop may read the same field many times, and
two fields at the same place may have the same name. Every value still needs its
own key.

## Decision Drivers

- No value may overwrite another
- The same key must lead back to the same field when encoding
- Usual descriptions must give short keys

## Considered Options

- No segment for unnamed fields; iteration index for loops; `#n` for other
  repetitions
- Type name for unnamed fields, one counter for everything else
- Refuse repetitions when loading

## Decision Outcome

Chosen option: "No segment for unnamed fields; iteration index for loops; `#n`
for other repetitions", because the usual case, an unnamed switch, gives the
shortest key, and no case is lost. See the rules below.

### Consequences

- Good: `#` starts a comment in descriptions, so it cannot appear in a name
- Bad: an iteration that holds no named field leaves no trace in the map

### Confirmation

Verified by the tests of FR-MAP-001, FR-MAP-003.

## Pros and Cons of the Options

### No segment for unnamed fields; iteration index for loops; `#n` for other repetitions

- Good: short keys in usual cases
- Good: all cases covered
- Bad: three rules to learn

### Type name for unnamed fields, one counter for everything else

- Good: fewer rules
- Bad: long keys; renaming a type breaks callers

### Refuse repetitions when loading

- Good: simplest
- Bad: valid descriptions would be refused

## More Information

| Case | Rule | Example of keys |
|---|---|---|
| Unnamed field | Adds no segment; its content takes the place of its parent | `speed` |
| Unnamed single value | The key of its parent, which is empty for the main type | `parent`, or an empty key |
| Unnamed array | Only the index of the element | `[0].x`, or `parent[0].x` |
| Field in a loop | The name takes the index of the iteration, starting at 0 | `sample[0]`, `sample[1]` |
| Structure in a loop | Same | `block[1].size` |
| Loop inside a loop | One index per loop, outermost first | `sample[0][2]` |
| Array in a loop | Iteration first, then element | `point[3][0]` |
| Same name met again at the same place, outside a loop | The second name takes `#2`, the third `#3`, in message order | `mode`, `mode#2`; `point.x`, `point#2.x` |
| Same name in two unnamed structures at the same place | Same rule: both are at the place of their parent | `x`, `x#2` |
| Two unnamed arrays at the same place | No name to number: the number ends the key | `[0].x`, `[0].x#2` |
| Same name twice in one iteration | The number comes before the index | `sample[0]`, `sample#2[0]` |
| Same name in two loops at the same place | The second loop numbers the name, in all its iterations | `sample[0]`, `sample[1]`, then `sample#2[0]` |
| Same name outside a loop and in it | No number: the index is enough to tell them | `tag`, then `tag[0]` |
| Array, then a loop with the same name | No other way to tell them: the number ends the key | `a[0]`, then `a[0]#2` |
| Same name in exclusive branches | Same key, since only one is present | `mode` |
| Variable | Same rules as a field | `ratio` |
| Global data | Not in the map | |
| Message identifier | A reserved key, besides the one of its field ([ADR 0032](0032-reserved-identifier-key.md)) | `@id` |

In a loop, the index counts iterations, not occurrences. A field present in
iterations 0 and 2 gives `extra[0]` and `extra[2]`, which tells the encoder in
which iteration each value belongs.

The number follows the repeated name, not the end of the key. All the values of
the second `point` then start with `point#2`, even if both hold different fields.
A structure without any value in the map is counted too.
