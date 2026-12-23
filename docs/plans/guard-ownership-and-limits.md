# Guard ownership, limits and settlements — implementation spec

Decided with the owner on 2026-12-23 (interview after an edge-case audit). Where this spec and older text in
`DECISIONS.md` disagree, this spec wins; `DECISIONS.md` gets a summary entry pointing here.

All paths are under `src/main/java/io/github/linusx1402/garrison/` unless stated otherwise. Line numbers are
from the audit (commit 767eaa1) and may have moved.

## Ground rules for the implementation

- **Every number below is a config value** (`GarrisonConfig`, visible and editable in the mod's config screen
  in the mod menu) unless marked as a constant. Defaults are given in brackets.
- **UI and help must match the feature set at every phase.** Each phase that changes behaviour also updates:
  the affected screens, the Help pages (`BoardHelpPage` and its sections), `en_us.json`, the README and
  `DECISIONS.md`. A phase is not done while help text describes old behaviour. Help text reads the live config
  values where it quotes numbers (caps, costs, reputation thresholds), so it never goes stale.
- **The Help section is shared**: the same help content (same sections, same collapsible headings) is
  reachable from the Garrison Board and from the new Personal Guards screen (Phase 4). Build it as one
  reusable help widget/page, not two copies.
- All UI rules in `DECISIONS.md` "Board and baton" still apply (readable at GUI scales 2/3/4/auto and
  320x240, wrapping/scrolling, nine-slice sprites, `LangKeysPresentTest`).
- Server decides everything; the client only shows. Validate every new packet on the server (reach,
  permission, caps, costs), rate-limit like `ServerHandlers`.
- No chunk loading anywhere (no tickets, no forceload). Unloaded guards are handled through saved data.
- Old saves must load. New saved fields have defaults.
- Commit per milestone. Do not merge.

## Phase 1 — Performance and robustness (no gameplay model change)

1. **Spread path searches.** `DutyGoal` path searches (`DutyGoal.java:136,173-218`) are staggered across
   ticks per guard (offset from entity id, like `DutyState.due()`), so many guards never search in the same
   tick. If moving the A* search off the server thread is feasible safely (vanilla `PathFinder` is not
   thread-safe and reads the level; only do it with a snapshot of the region), do it; otherwise stagger only.
   Timing is not critical. Document the choice in `DECISIONS.md`.
2. **"Stuck" instead of endless retries.** After `stuckAfterFailures` [5] failed attempts to reach a post,
   home or area, the guard stays where it is, behaves as a normal guard there (full defence, not the 3-block
   self-defence of `returning`), and is flagged *stuck*. It retries every `stuckRetryTicks` [2400]. The flag is
   shown on the board (guard list and detail) and on the territory map. Replaces the current "retry every 10 s
   forever" (`DutyGoal.java:261`; `DECISIONS.md` Guard behaviour, last bullet).
3. **Broken posts.** When a post or patrol point fails as in 2, re-check floor/headroom (same rule as
   `TerritoryService.java:291-303`). If it is no longer valid, mark it *blocked* on the map (tooltip says why).
4. **Leads and boats.** When a guard's lead is dropped or it dismounts, set `checkDistance` so the away rule
   (`maxReturnDistance`) is evaluated (`DutyState.java:127,210-227`). While it is a passenger, `DutyGoal` does
   not run (`DutyGoal.java:192`). This makes `DECISIONS.md` Guard behaviour bullet 4 actually true for leads.
5. **Leader gone.** A following guard whose leader is offline or in another dimension holds for
   `followHoldTimeoutTicks` [6000 = 5 min], then returns to its duty or home (`DutyState.java:200-207`).
6. **Deleted territories, unloaded guards.** In `DutyState.repair` (`DutyState.java:180-198`) a guard whose
   territory is gone goes home to that territory's **settlement centre**, the same as loaded guards in
   `TerritoryService.remove` (:95-105). Keep a small tombstone (deleted territory id → settlement id) in
   `GarrisonData` so repair can resolve it; prune tombstones after `tombstoneDays` [30] in-game days.
7. **Empty territories.** Assigning a guard to a territory that has nothing for the chosen role (no area; no
   free post; patrol with < 2 points) is refused with a clear message (`GuardOrders.java:76-107`). The board
   shows "nothing to guard" on such territories.
8. **Patrol spacing.** `addPatrolPoint` refuses a point more than `maxPatrolSpacing` [64] blocks from the
   previous one.
9. **Faster lookups.**
   - Board snapshot, trust removal and territory delete use `getEntitiesOfClass` with the settlement's box
     instead of iterating every guard in the level (`SnapshotFactory.java:107`, `TrustService.java:64-72`,
     `TerritoryService.java:305-311`). With the roster from Phase 2 this becomes a roster lookup.
   - Spatial index for `GarrisonData.settlementAt` (region → settlements).
   - Cache negative village-detection results per chunk for `noVillageCacheTicks` [6000]
     (`SettlementDetector`, `DutyState.java:111-112`, `ReputationEvents.java:108`).
10. **Live board refresh.** After any order or territory edit, push a fresh snapshot to every player who has
    that settlement's board open.

Help/UI for Phase 1: explain *stuck* and *blocked*, the refusal for empty territories, the hold timeout,
what happens when you pull a guard away on a lead.

## Phase 2 — Settlements: shape, naming, boards, dissolving

1. **Shape reach.** Village (naturally generated) settlements: every area/post/patrol point within
   `settlementRadius` + `villageShapeMargin` [96 + 32 = 128] of the centre. Board (player-founded)
   settlements keep `boardShapeReach` [192]. Replaces the constant `Limits.SHAPE_DISTANCE_FROM_CENTRE`.
   Existing shapes beyond the new limit stay but are shown with a warning; they cannot be extended.
2. **Detect the village first.** Placing a board runs village detection before falling back to a board
   settlement (`GarrisonBoardBlock.resolveSettlement`, `SettlementDetector.java:30-31`), so a board near an
   unknown village registers the village at its real centre (bell).
3. **Board just outside a settlement.** A board placed 97–192 blocks (`settlementRadius` to
   2 × `settlementRadius`) from an existing settlement's centre asks the placer: **join** that settlement (the
   board works as its board; the settlement's membership radius does not grow) or **found** a new one.
   Without an answer (screen closed) nothing is founded; the board asks again on next use.
4. **Breaking a board keeps everything** (already true, `GarrisonBoardBlock.java:64-77`). Keep it, and say so
   in the help: settings and territories live in the world data; re-placing the board within the
   settlement's radius reconnects.
5. **Names.**
   - Every settlement has a name.
   - If the Waystones mod is installed and a waystone stands inside the settlement, use its name (optional
     soft dependency, reflection or a compat module that only loads when the mod is present; re-read when the
     board opens).
   - Otherwise a generated name in a Germanic/medieval style (e.g. "Hohenbrück", "Altdorf"). Battle Brothers'
     own list is proprietary game data with no open license, so **do not copy it**; write an original syllable
     generator (prefix/suffix tables), seeded from the settlement id.
   - Players with the rank can rename at the board (same name sanitising as territory names).
   - Names show on the board title, the territory map, the personal screen and in messages.
6. **Dissolving.** A "Dissolve settlement" button on the board for players with the rank (confirmation
   dialog naming the settlement and what will happen). It deletes the settlement and its territories; guards
   are handled as in Phase 3 "Dissolve". Admin command `/garrison settlement list|dissolve` for operators.
7. **Config toggle** `autoDetectVillages` [true]: off means villages are never registered automatically; only
   boards found settlements.

Help/UI for Phase 2: settlement names and renaming, Waystones naming, shape reach per settlement kind,
board join/found prompt, breaking and re-placing boards, dissolving.

## Phase 3 — Ownership, membership and caps (the new model)

### Model

- A guard has an optional **owner** (player UUID; the existing commander field) and an optional
  **settlement membership** (settlement id). Both saved on the guard.
- **Membership is explicit.** Where a guard stands no longer decides which settlement it belongs to
  (replaces position-based `settlementAt(guard pos)` in `SnapshotFactory.java:86-89` and
  `ServerHandlers.inSettlement` :146-153).
  - Village-spawned guards (worldgen, `GuardSpawns`) are members of their village from the start, with no
    owner.
  - Any other guard is a member only after a player moves it in at the board.
- **Guard kinds that result:**
  - *Village guard*: member, no owner.
  - *Settlement guard (owned)*: member, owned by a player. The owner keeps ownership; the UI shows the owner.
  - *Personal guard*: owned, not a member.
  - *Stray*: neither. Base mod behaviour (wanders).
- **Saved roster.** `GarrisonData` keeps per settlement a roster of its members (uuid, name, owner, role,
  territory, last known position, last seen time) and per player a roster of personal guards. Updated when a
  guard changes state and periodically while loaded; dead guards are removed on death; stale entries (guard
  not seen for `rosterStaleDays` [30] in-game days and not found on load) are pruned. The board lists
  unloaded members greyed out, read-only ("not loaded — last seen at x y z"). The roster also replaces
  the full-level scans from Phase 1.9.

### Caps

- **Settlement cap** `settlementGuardCap` [32]: all members count, village-owned or player-owned.
- **Personal cap** `personalGuardCap` [8]: a player's owned guards that are not members of any settlement.
- **Over the cap** (config lowered, old worlds): existing guards stay; the count shows in red ("40 / 32");
  nothing new can join until below the cap.
- **Future growth (design hook only, not implemented now):** the cap per settlement is computed by one
  function `SettlementCaps.capFor(settlement)` that today returns the config value. Later it will add steps
  unlocked by reputation rank, a paid upgrade, villager count/jobs, quests or special blocks. The board
  (Standing or a new "Garrison" card) already has a place to show "Next step: requirements …" — show the
  current cap and, for now, "Upgrades: coming later".

### Village guards (unowned members)

- Any commander can order them, but only within their own settlement: they can only be assigned to that
  settlement's territories (which lie within 128 of the centre, Phase 2.1). They **cannot follow** a player.
- **Recruiting** one makes it a personal guard: needs `recruitMinReputation` [150] global reputation, a free
  personal slot, and emeralds: `recruitBaseCost` [8] + `recruitCostStep` [4] × (number of guards the player
  already owns that were recruited from that settlement). The guard leaves the settlement (frees a slot);
  the village does **not** get a replacement (for now).
- Releasing an owned guard (board button, `/garrison release`) sends it back to its origin village as an
  unowned member if that village still exists and has room; otherwise it becomes a stray. No refund.

### Personal guards and strays

- **Converting a villager** (base mod: right-click a villager with a sword or crossbow) needs
  `convertMinReputation` [200] and a free personal slot; refused otherwise with a message (hook the base mod's
  conversion interaction, server side). The new guard is a personal guard of that player.
- **Recruiting a stray** costs a free personal slot and `strayRecruitCost` [6] emeralds.
- **Moving into a settlement**: at a board, the owner moves a personal guard (that is near the board, within
  `BOARD_REACH`-like distance, or listed in their roster and loaded) into that settlement if it has room. It
  stays owned. Moving out again makes it personal (needs a personal slot).
- **Strays drift to villages.** About every `strayScanTicks` [1200], a stray looks for a village settlement
  within `strayVillageRange` [512] that is under its cap. If found, it wanders **loosely** toward it (random
  wander targets biased toward the village, not a straight path) and joins as an unowned member on arrival
  (inside the radius). No chunk loading: only happens while loaded.

### Dissolve (from Phase 2.6)

- Village guards of the settlement become strays.
- Owned members return to their owners as personal guards while the owner has free personal slots (oldest
  membership first); the rest lose their owner and become strays.

### Existing worlds

- Guards already claimed under the old rules stay owned. On first load, a claimed guard inside a settlement
  that has a territory assignment there becomes an owned member; other claimed guards become personal (may
  exceed the personal cap; no new ones until below it). Unclaimed guards with HOME at a village become
  members of it.

### Authority

- Rework `CommandPolicy`/`Authority`/`GuardOrders` for the model: owners and players they trust order owned
  guards; any commander orders village guards within their settlement; strays can only be recruited.
  Without the rank, owners keep the simple orders (follow, stay, home) for personal guards.

Help/UI for Phase 3: guard kinds, ownership display everywhere a guard is shown (board list, detail, Guard
Orders, personal screen), both caps with live numbers, recruiting costs and reputation thresholds, moving
guards in and out, releasing, strays drifting to villages, converting villagers needs reputation.

## Phase 4 — Personal Guards screen

- Opened with a **keybind** (default unbound or a free key such as `G`; configurable in Controls).
- Lists the player's personal guards (and, in a second section, their owned settlement guards, read-only
  except "move out") with name, location (coordinates and dimension, distance), state (following, holding,
  camp, stuck, not loaded — from the roster).
- **Camp:** the player can draw **one area** (circle radius ≤ `campMaxRadius` [24] or rectangle of similar
  size, drawn within reach of the player) and up to `campMaxPosts` [2] guard posts. It persists when the
  player leaves. Redrawing replaces it. Personal guards can be set to guard the camp (area or a post). The
  camp is saved per player; same validation rules as territory shapes (server side).
- **Controls per guard:** follow me, stay here (hold), guard the camp / a camp post, move to settlement (only
  while near that settlement's board), dismiss to stray, rename. **Recall all:** every loaded personal guard
  follows the player.
- **Follow and Unfollow are one button, never both** (UI review U2, `docs/plans/ui-review.md`). The guard
  snapshot carries a follow state (`NONE | FOLLOWING_YOU | HOLDING_FOR_YOU | FOLLOWING_OTHER`). The card slot
  shows **Follow** when the guard is not following the player, and **Unfollow** while it follows them or holds
  for them (leader offline, Phase 1.5). It swaps straight away on click. This applies to this screen and to
  every other place `GuardPanel` is used (board Guards page, Guard Orders). Build the follow state into the
  snapshot here, so the UI review's U2 only has to reuse it.
- Small map like the board's territory map, showing the camp, posts, the player and loaded guards.
- **Help:** the screen has a Help button/card opening the same shared help content as the board.

## Help content (all phases, final state)

The Help pages (shared between board and personal screen, collapsible sections) must cover, with live config
numbers:

- Reputation and commander rank (existing).
- Guard kinds: village, owned settlement guard, personal, stray; who can order which.
- Caps: settlement cap, personal cap, what happens over the cap, "upgrades coming later".
- Getting guards: recruiting village guards (reputation + emerald cost formula), recruiting strays, converting
  villagers (reputation gate), releasing (no refund).
- Settlements: names and Waystones, shape reach (village vs board), placing/breaking/re-placing boards, the
  join/found prompt, dissolving.
- Territories and roles: area, post, patrol (spacing limit), empty territories are refused.
- Guard states: stuck, blocked posts, away, holding when the leader is gone (timeout), not loaded.
- Personal Guards screen: keybind, camp area and posts, controls.
- Strays drifting to villages.

## Edge cases kept as is (decided)

- No total walking limit for assigned guards (`DutyGoal` legs are bounded per search); guards only travel
  while loaded.
- Ordering an unloaded guard is impossible; the roster only shows it.
- Forged-packet handling stays as is (already validated server side).
- Reputation stays one global score per player.

## Suggested milestones for an orchestrated run

1. Phase 1 (items 1–10), with gametests where practical (`/garrisondev`, gametest source set).
2. Phase 2.
3. Phase 3 model, roster, caps, migration (biggest; split into model+roster, caps+recruiting, strays,
   authority, migration if needed).
4. Phase 4 personal screen.
5. Final help/README/DECISIONS pass and a full UI check at GUI scales 2/3/4/auto and 320x240.
