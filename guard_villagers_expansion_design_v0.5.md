# Guard Villagers Expansion — Design & Feasibility Notes

**Document version:** 0.2  
**Status:** Active brainstorming  
**Target Minecraft version:** 26.4  
**Mod loader:** NeoForge  
**Base mod:** Guard Villagers  
**Project focus:** Player interaction, guard command, territory management, patrol behaviour and mounted guards

---

## 1. Project vision

Expand Guard Villagers with natural-feeling player control and more capable settlement defence. Guards should work for naturally generated villages and player-built settlements such as castles, keeps, towns, forts and outposts.

The expansion should feel vanilla-like: commands should be understandable in-world, earned through trust or service, and avoid turning guard management into a complex strategy interface.

Core pillars:

1. **Command and trust:** Give the player lasting, earned authority to interact with and direct guards.
2. **Territory and patrol:** Define where guards operate, where they patrol and where they return.
3. **Reliable behaviour:** Reduce wandering and lost followers; improve group patrols and alerts.
4. **Mounted mobility:** Add mounted guards by reusing suitable vanilla riding and combat behaviour.

## 2. Target platform and compatibility

- Target: Minecraft 26.4.
- Loader: NeoForge.
- Base dependency: Guard Villagers, with the exact compatible release pinned during development.
- Prefer a separate expansion mod depending on Guard Villagers, if its public API and entity access make this practical.
- Inspect the 26.4 source/JAR before implementation. Do not assume older class names, AI goals or interaction code remain unchanged.
- Prefer supported NeoForge events and public APIs. Use mixins/access transformers only where necessary and document each compatibility hook.

The Guard Villagers project currently lists a 26.4 NeoForge release. Its published description says guards trust players to open their inventory based on high reputation, Hero of the Village, or player conversion. Confirm the exact behaviour against the installed 26.4 build before coding.

Reference:
- https://www.curseforge.com/minecraft/mc-mods/guard-villagers
- https://www.curseforge.com/minecraft/mc-mods/guard-villagers/files
- https://modrinth.com/mod/guard-villagers

## 3. Mounted guards

### 3.1 Concept

Add biome-appropriate mounted guards with distinct battlefield roles.

| Mount | Equipment | Role | Typical environment |
|---|---|---|---|
| Horse | Spear | Mobile patrol, interception, open-terrain response | Plains, savanna and other suitable horse biomes |
| Camel | Crossbow | Mobile ranged support and desert patrol | Desert and other suitable dry biomes |

Camel guards should occupy the rear passenger seat where possible. Consider whether the front seat remains available to a player.

### 3.2 Reuse vanilla behaviour

**Preferred approach:** Reuse vanilla riding, navigation, passenger positioning and combat mechanics wherever possible rather than implementing a complete mounted AI system from scratch.

Potentially reuse:
- Mount/passenger handling and seat positioning.
- Existing mounted navigation and movement.
- Spear combat mechanics and movement-related attack behaviour.
- Ranged attack logic suitable for crossbows.

Custom code will still be needed for:
- Guard allegiance and target selection.
- Equipment assignment and persistence.
- Biome-dependent spawning.
- Guard-specific combat priorities.
- Mount ownership, despawning and recovery behaviour.

Do not copy an entire hostile mob AI without checking its target-selection and aggression rules. A guard must remain allied to the player, villagers and other guards.

### 3.3 Open questions

- Are mounted guards naturally generated, recruited, or both?
- Should guards spawn already mounted, or should existing guards be mountable?
- Should a camel's second passenger seat be usable by the player?
- Should mounted guards have a larger follow distance and a special catch-up behaviour?
- What happens if a mount dies or the guard is dismounted?

**Feasibility:** Medium–high. Reusing vanilla systems should reduce the amount of custom AI required.

---

## 4. Home position and idle behaviour

Guards currently appear to wander outside village boundaries over time. Investigate whether this is caused by existing patrol, wander or target goals before adding a competing system.

Proposed behaviour:
- Each guard has a home position or assigned territory.
- While idle, guards prefer to remain within a configurable operating radius.
- Guards may wander naturally within that radius instead of constantly walking to one exact block.
- Guards may leave to respond to threats, then return when safe.
- The home position can be separate from the territory's geometric center.

Avoid forcing every idle guard to stand at the town center. The aim is to prevent permanent drift while preserving believable movement.

**Feasibility:** Low–medium, depending on how the base mod's AI goals are structured.

---

## 5. Garrison Commander's Tool

A dedicated tool lets the player define guard territories and patrol areas. It should provide a clear in-world preview before confirming a selection.

### 5.1 General territory mode

Support two shapes:

**Square / rectangular area**
- Select using two opposite corners, or a center and radius.
- A square may be preferable for a radius-based selection; a two-corner selection naturally creates a rectangle.
- Decide whether the interface should expose both variants or use one consistent interaction.

**Circular area**
- Select a center and radius.
- Useful for a keep, courtyard, village center or outpost.

### 5.2 Additive areas

Players can add multiple separate areas to the same territory. Example castle territory:

- Main courtyard: circular area.
- North wall: rectangular area.
- South wall: rectangular area.
- Gatehouse: small square area.
- Watchtower: small circular area.

Store these as separate area definitions rather than merging them into one large bounding box. This preserves the intended shape and makes later editing possible.

### 5.3 Selection preview

Before confirming, display a client-side visual preview:
- Existing territory: green or another calm colour.
- New selection: yellow.
- Invalid selection: red.
- Optional home/center marker: blue.

Suggested visual treatment:
- Translucent fill or subtle block-face overlay.
- Clear perimeter outline.
- Preview updates as the player aims or changes the radius.
- Confirm and cancel feedback.
- Keep the preview readable without obscuring the world.

### 5.4 Editing and removal

The tool must support removing an existing area. Otherwise players can only expand territories and cannot correct mistakes.

Potential interaction:
- Add mode: create a new area.
- Remove mode: select an existing area or remove the area containing the targeted block.
- Inspect mode: show the territory name, shape and assigned guards.

### 5.5 Territory behaviour

- Guards prefer to remain within the union of the territory's areas.
- Guards can move between connected or reachable areas where appropriate.
- Guards may temporarily leave to fight threats.
- They return to an appropriate area after combat.
- Multiple territories can exist independently (castle, village, remote outpost).
- A territory should be assignable to multiple guards.

### 5.6 Important distinction: territory versus patrol route

These are separate concepts:

- **Territory:** Where the guard is allowed or expected to operate.
- **Patrol route:** The points or path the guard should travel.
- **Home position:** Where the guard returns when idle.
- **Guard post:** A fixed position where the guard should remain.

A territory should not automatically mean that the guard walks randomly through every block in it.

**Feasibility:** Medium for geometric areas and previews; high for robust fine-grained navigation.

---

## 6. Fine-grained patrol areas

The second tool mode should allow players to define specific walkable regions, for example a castle wall walkway while excluding crenellations and other unsuitable blocks.

Potential approaches:
1. **Patrol nodes:** Player places nodes on valid standing positions; nodes are connected into a patrol route.
2. **Marked walkable region:** Player marks a set of valid positions or a connected region; the guard can choose positions within it.
3. **Hybrid:** Use a broad territory plus optional nodes or marked paths for precise patrol behaviour.

Recommended starting point: patrol nodes or a hybrid approach. A simple cuboid selection cannot reliably describe a narrow wall walkway with gaps and obstacles.

The system must account for:
- Valid standing blocks and headroom.
- Connected paths and unreachable segments.
- Different guard sizes and mounted versus unmounted movement.
- Falls, ladders, stairs, doors and other pathfinding edge cases.
- Avoiding repeated pathfinding calculations every tick.

**Feasibility:** High complexity. Prototype after general territories work reliably.

---

## 7. Guard posts and night watch

### 7.1 Guard posts

A guard post is a specific position assigned to a guard. It is related to, but distinct from, a patrol route.

Examples:
- Gate.
- Watchtower.
- Bridge.
- Important entrance.
- Wall section.

A posted guard should remain near the post while idle and leave only for permitted threat responses.

### 7.2 Night watch

At night, guards could favour defensive positions:
- Prefer assigned walls, towers and entrances.
- Patrol entrances more frequently.
- Remain closer to posts.
- Potentially use a different patrol route at night.

This should be an optional behaviour or configuration, not a requirement for every territory.

**Feasibility:** Medium, depending on existing schedule and AI systems.

---

## 8. Alerts and reinforcement

When a guard detects a hostile threat, nearby guards may receive an alert and respond.

Possible behaviour:
- Alert guards within a configurable radius.
- Guards assigned to the same territory respond first.
- Posted guards may hold their positions unless the threat is close.
- Guards return to their posts or patrol routes after the threat is gone.
- Avoid every guard in a large settlement converging on one point if doing so leaves other entrances undefended.

A future extension could allow a designated mobile reserve to respond while wall and gate guards hold position.

**Feasibility:** Medium–high. Requires careful target sharing, cooldowns and coordination to avoid pathfinding spikes.

---

## 9. Follow system improvements

The base mod already has a follow system. The expansion should improve its reliability rather than create a separate competing follow mode.

Goals:
- Reduce guards becoming lost or left behind.
- Increase effective follow distance for mounted guards.
- Improve catch-up behaviour when the player travels quickly or crosses difficult terrain.
- Preserve the existing follow interaction and player expectations.

Potential improvements:
- Different follow-distance settings for mounted and unmounted guards.
- More reliable navigation retargeting when the player moves.
- A catch-up state when the guard falls significantly behind.
- A safe recovery/teleport rule only as a last resort, if appropriate and configurable.
- A recall command or whistle/bell interaction for guards that are genuinely lost.
- Persist follow state correctly through chunk unloading and reloading.

Avoid making guards teleport constantly. Recovery should be rare, safe and predictable.

**Feasibility:** Medium. First inspect why guards are lost: navigation range, path recalculation, chunk loading, mount speed, obstacles or follow-goal conditions may require different fixes.

---

## 10. Small-group patrols

If a territory has enough guards assigned to patrol, allow them to patrol in pairs of two.

Proposed behaviour:
- Pair guards into two-person patrol groups.
- Each pair follows the same patrol route.
- One guard can act as the group's navigation leader while the other follows nearby.
- Keep the pair together without requiring exact formation movement.
- Re-form the pair if one guard is temporarily distracted by combat.
- If the guard count is odd, one guard can patrol alone or join a partial group depending on configuration.

Example:
- 2 guards: one patrol pair.
- 4 guards: two patrol pairs.
- 5 guards: two pairs and one solo guard, or one pair plus a three-guard group only if group size is later configurable.

Pairing should be based on guards assigned to the same territory or route, not simply every guard in the world.

Do not confuse this with the existing player-follow system. This is coordinated autonomous patrol behaviour.

**Feasibility:** Medium–high. A leader/follower approach is likely simpler and more robust than independent pathfinding for both guards.

---

## 11. Player trust, authority and guard interaction

### 11.1 Current problem

Guard interaction is currently restricted by trust conditions, typically high village reputation, Hero of the Village, or having converted the guard.

The expansion needs a way for a player to gain lasting authority to command guards without making access trivial.

### 11.2 Design principle

Separate **inventory trust** from **command authority** where possible.

A player may earn the right to direct guards without necessarily receiving unrestricted access to every guard's equipment.

### 11.3 Proposed progression: recognized commander

Possible vanilla-like progression:
1. The player builds reputation through normal village actions: trading, helping villagers and defending the settlement.
2. Guards gradually become more willing to accept commands as reputation improves.
3. Once a suitable trust threshold is reached, the player receives permanent command recognition for that village or guard group.
4. Hero of the Village can grant temporary access or act as a shortcut, but should not be the only long-term route.
5. A guard personally recruited or converted by the player may recognize that player immediately, subject to balance.

Possible in-world confirmation:
- A guard salutes or acknowledges the player.
- A village bell or town-center interaction registers the player as a trusted defender.
- A simple crafted insignia or captain's token could formalize the appointment, but should require earned trust rather than bypass it.

### 11.4 Balance options to test

**Option A — Reputation only**
- Reach a high reputation threshold.
- Authority remains persistent while reputation stays above a lower maintenance threshold, or becomes permanent once earned.

**Option B — Reputation plus service**
- Reach a moderate reputation threshold.
- Complete a meaningful service condition, such as helping defend the village or contributing resources.
- Authority becomes permanent for that village.

**Option C — Captain's appointment**
- Reach a reputation threshold.
- Use a modest crafted insignia or interact with a village authority point.
- The appointment is recorded for that player and settlement.

Recommended direction: Option B or C. They give the player a clear achievement while keeping the system grounded in vanilla village reputation and activities.

### 11.5 Scope and permissions

Decide whether authority applies to:
- One specific guard.
- All guards in a village.
- A player-created territory.
- All guards owned/assigned by the player.

Recommended initial rule: command authority is associated with a settlement or territory, while personally recruited guards can recognize their recruiter. Multiplayer permissions must be considered so one player's authority does not automatically grant another player control.

**Feasibility:** Medium. Requires persistent player/settlement trust data and a clear permission model.

---

## 12. Future ideas

- More guard roles: town guard, wall guard, gate guard, mounted patrol and mobile reserve.
- More advanced formations.
- Additional guard equipment and role-specific loadouts.
- More elaborate garrison organization.
- Optional configuration for patrol size, follow distance and territory behaviour.

These are future candidates, not initial implementation requirements.

---

## 13. Recommended implementation order

| Order | Feature | Estimated complexity |
|---|---|---|
| 1 | Inspect base mod AI, interaction and data persistence | Research |
| 2 | Persistent home position and idle return behaviour | Low–medium |
| 3 | Player authority/trust progression | Medium |
| 4 | General square/circle territory tool with preview | Medium |
| 5 | Additive areas, inspect and remove operations | Medium |
| 6 | Guard posts and basic patrol assignment | Medium |
| 7 | Follow reliability improvements | Medium |
| 8 | Two-guard patrol groups | Medium–high |
| 9 | Night watch and alert/reinforcement behaviour | Medium–high |
| 10 | Mounted guards using vanilla behaviour | Medium–high |
| 11 | Fine-grained walkable areas and advanced routes | High |

This order is provisional. Mounted guard work may move earlier if the 26.4 base mod exposes suitable riding hooks.

---

## 14. Research and implementation checklist

- [ ] Obtain the exact Guard Villagers 26.4 NeoForge source or development workspace.
- [ ] Confirm the mod ID, dependency metadata and license requirements.
- [ ] Identify guard entity classes and public interaction hooks.
- [ ] Map existing AI goals: idle, wander, patrol, follow, combat and return-home.
- [ ] Determine how guard reputation and player trust are stored.
- [ ] Identify vanilla mounted hostile entity goals and passenger setup suitable for reuse.
- [ ] Prototype a single mounted guard before implementing spawning.
- [ ] Prototype a square/circle preview and server-authoritative confirmation.
- [ ] Decide territory ownership and multiplayer permissions.
- [ ] Test persistence across save/reload and chunk unload/reload.
- [ ] Profile pathfinding with many guards and multiple areas.

## 15. Design principles

1. Prefer vanilla systems over custom implementations when they fit.
2. Keep the expansion separate from the base mod where practical.
3. Make player authority earned, persistent and understandable.
4. Keep territory, patrol route, home position and guard post as distinct concepts.
5. Allow emergency combat behaviour without permanently losing territory discipline.
6. Make previews and commands clear before committing changes.
7. Prioritize reliable behaviour and performance over feature count.
8. Keep multiplayer permissions and persistence in the design from the beginning.


---

# Addendum — Design updates (v0.3)

## 16. Persistent follower recovery

### 16.1 Goal

Improve the existing follow system so guards do not get permanently lost when the player moves faster than they can pathfind, travels across difficult terrain, or leaves the guard's chunk unloaded. This must include mounted guards and their mounts.

### 16.2 Proposed approach: dormant follower records

A guard in active follow mode is registered to its owner/player. The system tracks:
- Guard UUID.
- Last known position and dimension.
- Full guard entity data needed to restore its state.
- Mount UUID and full mount data, when mounted.
- Riding/passenger relationship.
- Follow state and relevant guard assignment data.

When a follower falls sufficiently far behind and recovery is appropriate, the mod serializes the guard and mount while their entities are still loaded, then safely removes the active entities. The player retains a persistent dormant follower record.

When the player reaches a suitable destination, the mod restores the guard and mount near the player, re-establishes the riding relationship and resumes following.

**Important technical clarification:** An entity in an unloaded chunk cannot be directly teleported by ordinary entity logic. A stored coordinate alone is not enough to restore an unloaded entity. The proposed solution is to save a complete entity snapshot while it is loaded, then recreate the entity group near the player later. This avoids needing the source chunk to remain loaded during recovery.

### 16.3 Recovery rules and safeguards

- Only guards actively following the player qualify.
- Do not recover guards currently engaged in combat.
- Do not recover dismissed guards or guards assigned to a fixed post/patrol.
- Preserve equipment, inventory, health, effects, custom data and relevant persistent state.
- Preserve the complete mount/passenger relationship.
- Prevent duplication using persistent UUID/record state and a careful save/restore lifecycle.
- Recover only in an appropriate dimension unless cross-dimension following is explicitly designed.
- Find a safe, loaded spawn position near the player.
- Avoid spawning inside blocks, lava, hazards, or unsafe drops.
- Respect multiplayer ownership and player logout/reconnect.
- Handle crashes or world saves during the transition so the entity cannot be lost or duplicated.

### 16.4 Implementation caution

This is more complex than increasing the follow distance. It effectively creates a small entity stasis/serialization system. Prototype it with one unmounted guard first, then a mounted guard, before enabling it for groups.

Investigate whether the base mod already has a reliable follow-state hook. Recovery should be a fallback for genuinely lost followers, not a frequent replacement for normal pathfinding.

**Feasibility:** Medium–high to high, depending on entity serialization, mount restoration and crash-safe persistence.

---

## 17. Village reputation and recognition

### 17.1 Goal

Introduce a transparent, vanilla-friendly way for players to earn lasting command authority over guards. Reputation should be the foundation. A small service or appointment requirement can make permanent recognition feel earned without requiring a full quest system.

### 17.2 Potential reputation sources

| Activity | Suggested reward |
|---|---|
| Successfully defending a village raid | High |
| Killing eligible hostile mobs within village boundaries | Low |
| Saving villagers from hostile mobs | Medium |
| Helping defend a village under attack | Medium–high |
| Trading with villagers | Low |
| Repeatedly helping the same village | Diminishing returns |

Exact values and reward rules are not decided.

### 17.3 Hostile mob kill tracking

Track eligible hostile mobs killed within the village's recognized boundaries.

Anti-exploit safeguards:
- Only eligible hostile mobs count.
- A mob can only grant reputation once.
- Use diminishing returns for repeated kills.
- Add a village-wide cooldown and/or capped reputation reward over a time window.
- Raid defence should be worth substantially more than ordinary hostile mob kills.
- Consider whether the mob posed a credible threat to villagers or the settlement.
- Avoid rewarding kills in sealed mob farms or kills far from any village activity.

The exact definition of village boundaries and eligible threats must be researched against Minecraft 26.4 and the base mod.

### 17.4 Reputation display

Players should be able to see:
- Current reputation or standing.
- Thresholds for each permission.
- Which permissions are unlocked.
- How reputation can be earned.
- Whether a benefit is permanent, temporary or conditional.

A **Village Ledger**, **Town Records** board, or interaction with the village bell is a possible vanilla-friendly presentation.

The interface should use the actual reputation data and thresholds, not hardcoded illustrative values.

### 17.5 Recognition progression

Potential progression:
1. **Outsider:** Normal restrictions.
2. **Trusted resident:** Basic recognition.
3. **Recognized commander:** Permanent authority to issue guard commands and assign territories/routes.
4. **Master of the garrison:** Potential future advanced permissions.

Possible unlock condition:
- Reach a reputation threshold.
- Complete a service requirement, such as contributing to village defence.
- Receive permanent recognition for that settlement.

Hero of the Village may provide a temporary trust benefit, but should not be the only path to permanent command authority.

### 17.6 Reputation and future progression

A skill tree is a possible later expansion, not an initial requirement.

Possible future branches:
- **Commander:** More guard-control and assignment options.
- **Defender:** Better defensive coordination.
- **Marshal:** Advanced patrol and group commands.
- **Master of the Garrison:** Advanced garrison management.

Start with clear reputation thresholds and permissions. Keep the underlying data extensible enough to support future specializations.

**Feasibility:** Medium. Requires identifying the base game's and base mod's reputation/interaction systems, deciding whether to reuse or extend them, and persisting recognition per player and settlement.

---

## 18. Separate command authority from inventory access

The expansion should not unnecessarily replace or complicate the base mod's inventory-access progression.

Current design understanding: Guard Villagers permits inventory access after a sufficiently strong trust condition, such as high reputation, Hero of the Village or a successful raid-related condition. Verify the precise 26.4 behaviour before implementation.

Keep the systems distinct:

| Permission | Progression |
|---|---|
| Open guard inventory | Existing Guard Villagers mechanics |
| Give individual commands | New recognition/command system |
| Assign territories | New command authority |
| Set patrol routes | New command authority |
| Coordinate patrol groups | Potential future advanced command permission |

The expansion's main progression should be about organizing and directing guards, not adding another redundant inventory unlock.

---

## 19. Hybrid territory ownership and assignment

**Decision:** Use a hybrid approach.

- Territories belong to a player/settlement context.
- Guards are explicitly assigned to one or more territories.
- Guards within a territory can have individual roles such as wall guard, gate guard, post guard or patrol.
- Patrol groups are formed from guards assigned to the same patrol.
- A guard should have a clear active assignment to avoid conflicting home, follow and patrol goals.
- Multiplayer permissions must determine who can create, edit and assign guards to a territory.

This avoids requiring every guard to have a completely independent territory while preserving individual roles and assignments.

---

## 20. Updated implementation priorities

| Order | Feature | Estimated complexity |
|---|---|---|
| 1 | Inspect base mod AI, follow, reputation and persistence | Research |
| 2 | Persistent home position and idle return behaviour | Low–medium |
| 3 | Reputation display and permanent command recognition | Medium |
| 4 | General square/circle territory tool with preview | Medium |
| 5 | Additive areas, inspect and remove operations | Medium |
| 6 | Hybrid territory ownership and guard assignment | Medium |
| 7 | Guard posts and basic patrol assignment | Medium |
| 8 | Follow reliability improvements | Medium |
| 9 | Dormant follower recovery, initially unmounted | Medium–high |
| 10 | Mounted follower recovery and mount restoration | High |
| 11 | Two-guard patrol groups | Medium–high |
| 12 | Night watch and alert/reinforcement behaviour | Medium–high |
| 13 | Mounted guard spawning and combat integration | Medium–high |
| 14 | Fine-grained walkable areas and advanced routes | High |
| 15 | Optional quest/skill progression | Future |

The order is provisional and should be revised after inspecting the 26.4 NeoForge source and testing the smallest prototypes.

## 21. New research checklist

- [ ] Determine how Guard Villagers stores and updates follow state.
- [ ] Determine how entity NBT and persistent data can be safely serialized and restored in NeoForge 26.4.
- [ ] Prototype dormant storage and restoration of one unmounted guard.
- [ ] Prototype restoration of a guard riding a horse.
- [ ] Prototype restoration of a guard riding a camel, preserving passenger position.
- [ ] Test world save, server restart and crash/reload during follower storage.
- [ ] Test player logout/reconnect and dimension changes.
- [ ] Identify the vanilla village boundary/POI mechanics used in 26.4.
- [ ] Identify existing reputation data and whether the expansion should reuse or supplement it.
- [ ] Define eligible hostile mobs and anti-farming rules.
- [ ] Design the reputation/permission display.
- [ ] Define settlement ownership and multiplayer command permissions.


---

# Addendum — Design updates (v0.4)

## 22. Reputation: layered diminishing returns

### 22.1 Design goal

Repeatedly performing the same easy activity in one village should provide progressively less reputation. This is in addition to the general diminishing returns for repeatedly helping the same village.

The system should distinguish between different contribution categories. Repeated trading should not reduce the reward for defending a raid, for example.

### 22.2 Two layers of diminishing returns

**Layer A — Activity-specific diminishing returns**

Each repeatable activity category has its own counter and reward decay.

Examples:
- Hostile mob kills inside village boundaries: strong diminishing returns.
- Trading: strong diminishing returns.
- Saving villagers: moderate diminishing returns.
- Defending a raid: limited reward per raid event, with a broader repeat contribution modifier.
- Major village defence achievements: higher-value, less frequently repeatable rewards.

**Layer B — General village-help repetition**

A broader modifier reduces rewards when the player repeatedly performs the same general category of service for the same village over time.

The two layers should be applied together, but avoid making rewards collapse to zero too quickly.

### 22.3 Proposed reward model

A possible model is:

`Final reward = Base reward × Activity repeat multiplier × General village repeat multiplier`

The multipliers should be bounded by a configurable minimum, and recover gradually over time.

An illustrative hostile-mob example might use:
- First eligible kill in a reward window: 100%.
- Second: 75%.
- Third: 50%.
- Fourth: 25%.
- Further kills: 10%.

These values are placeholders for playtesting, not final balance.

### 22.4 Tracking and exploit resistance

Track contribution counters per player, per village and per activity category. Consider:
- A rolling time window or gradual recovery instead of an immediate reset.
- Per-event limits for raid rewards.
- One-time reward flags for individual mobs or events to prevent duplicate processing.
- Eligible hostile mob types and proximity/threat rules.
- Excluding farm-like or non-threatening kills where practical.
- A cap on reputation earned from repeatable activities during a time period.

Avoid overengineering the first version. Start with a small number of activity categories and configurable reward curves.

---

## 23. Persistent follower recovery: restore at the original location when possible

### 23.1 Additional requirement

When a following guard is stored as a dormant record, it should not permanently disappear from its original location. If the player later returns and the original chunk becomes loaded, the guard should reappear there.

The system therefore needs two possible restoration destinations:

1. **Original position:** Restore the guard at its stored location when that chunk becomes loaded again.
2. **Player catch-up position:** If the guard is still dormant and the player needs it to catch up, restore it at a safe position near the player.

### 23.2 Required stored state

At minimum, preserve:
- Guard UUID and complete entity data.
- Dimension and exact position.
- Yaw and pitch / look direction.
- Relevant motion or movement state where safe to restore.
- Health, equipment, inventory, effects and persistent data.
- Follow state and player association.
- Mount UUID and complete mount data, if mounted.
- Full passenger tree and seat relationship.
- Original storage time or recovery state, as needed to prevent duplication.

### 23.3 Restoration priority and lifecycle

Suggested behaviour:
- While the original entity and mount are loaded, serialize them as a single follower group and remove the active entities safely.
- Keep a persistent dormant record in world/server saved data.
- If the original chunk becomes loaded before player catch-up recovery is triggered, restore the group at its original position and orientation.
- If catch-up recovery is triggered first, restore the group near the player and consume the dormant record.
- Never restore both copies. The record must have a clear state transition and be removed only after successful restoration.
- If the original chunk loads due to another player or system, restoration at the original position is still a valid outcome, subject to ownership and multiplayer rules.
- If the player is in another dimension, do not silently move the guard across dimensions unless that behaviour is explicitly supported.

### 23.4 Technical cautions

- A dormant record is not a live entity. The mod must listen for or otherwise detect the original chunk becoming available and restore the entity group safely.
- The record must survive server restarts.
- Save/restore must be crash-safe to avoid entity duplication or permanent loss.
- Validate the original position before restoration. If it is obstructed or dangerous, find a nearby safe position and preserve the original location as metadata if useful.
- Mounted entities must be restored in the correct order, with the passenger relationship rebuilt after both entities exist.
- Test multiple players and overlapping chunk loads.
- This is a more advanced feature than ordinary teleportation and should be prototyped separately.

**Feasibility:** High complexity, but conceptually achievable with persistent entity snapshots and chunk-load-aware restoration. Exact NeoForge 26.4 hooks and lifecycle behaviour require source/API research.

---

## 24. Village garrison building and command station

### 24.1 Design direction

Do not overload the village bell with another major interaction. The bell should retain its vanilla purpose.

Instead, introduce a village building dedicated to the garrison, such as:
- Barracks.
- Guard tower.
- Armory.

The building can have both a gameplay purpose and a dedicated interaction block.

### 24.2 Proposed building roles

**Barracks**
- Increases the village's guard capacity or initial guard count.
- Provides a natural home for guards.
- Could be added to village generation or built by players.
- Could have tiers or upgrade stages in a future version.

**Guard tower**
- Provides a defensive post or watch position.
- Could support night-watch behaviour and local threat detection.
- Should not necessarily increase the total guard count unless balancing supports it.

**Armory**
- Provides a thematic place for equipment and guard inventory-related features.
- Could be a later building or a room within the barracks rather than a separate required structure.

### 24.3 Dedicated interaction block

Place a special block in the barracks, provisionally named **Garrison Board**, **Garrison Desk** or **Commander's Table**.

Possible functions:
- View the player's standing with the village.
- See reputation thresholds and unlocked permissions.
- Register or confirm permanent command recognition.
- View the village's guards and available garrison capacity.
- Assign guards to territories and patrols.
- Inspect existing territory areas and remove them.

The bell remains responsible for its normal village alert function.

### 24.4 Natural progression

Possible flow:
1. A village has a barracks or a player builds one.
2. The building provides a garrison capacity benefit.
3. The player earns sufficient reputation and service recognition.
4. The player uses the Garrison Board to become a recognized commander.
5. The player can assign guards, territories and patrols through the board or the dedicated command tool.

The board should not grant authority for free. It is the place where earned recognition is formalized and garrison management happens.

### 24.5 Compatibility and world generation questions

- Should new villages have a chance to generate with a barracks?
- Should existing villages without one still be able to use basic guard features?
- Can players construct the building manually using a recognized block/structure layout?
- Does the barracks increase the initial number of guards, the maximum guard capacity, or both?
- How should the system behave with villages that already have more guards than the new capacity?
- Should the garrison board be tied to a village/settlement identity or a player-created territory?

**Recommended starting point:** Add a Barracks building with a Garrison Board block. Let the barracks increase guard capacity, while the board handles reputation display and command/territory management. Treat guard towers and armories as optional future structures.

---

## 25. Updated design decisions and open questions

### Current decisions
- Use persistent dormant follower records as the preferred recovery approach.
- Restore followers at their original stored location if that chunk becomes loaded before catch-up recovery.
- Restore near the player if catch-up recovery is triggered first.
- Store look direction, position, dimension, mount and passenger data.
- Apply both activity-specific and general repetition diminishing returns to reputation.
- Keep reputation activities independent enough that repeating one activity does not penalize unrelated contributions.
- Do not repurpose the village bell as the main garrison interface.
- Explore a Barracks building with a dedicated Garrison Board.
- Barracks should increase guard capacity; exact initial-spawn and capacity rules remain open.

### Open questions
- Should reputation be tracked separately for each village, or shared across a player's settlements?
- Should the Barracks increase initial naturally spawned guards, maximum guard capacity, or both?
- Should players be able to construct a Barracks manually, and how should it be recognized?
- Should the Garrison Board be the main management interface, with the command tool reserved for in-world area selection?
- What exact reputation decay/recovery windows feel fair without making grinding optimal?


---

## Addendum 26: Reputation diminishing returns — lower floor and raid-farm resistance

The reputation system uses two independent diminishing-return layers:

1. **Activity-specific repetition multiplier** — tracks repeated rewards for a particular activity category in a particular village.
2. **General village-help repetition multiplier** — reduces rewards when the player repeatedly farms reputation-generating help in the same village overall.

The final reward remains:

`Final reward = Base reward × Activity repetition multiplier × General village-help multiplier`

### Minimum multiplier

- Repetition multipliers may eventually fall as low as **1% of the base reward**.
- The 1% value is a floor, not a point at which the system must stop tracking activity. Repeated actions can remain almost worthless for reputation while still being recognized for other gameplay purposes.
- Recovery should be gradual and time-based, rather than resetting immediately when the player leaves and returns.
- Activity categories remain separate, so repeatedly trading does not directly exhaust the player's raid-defence reward category.

### Raids and raid farms

Raids need particularly strong diminishing returns because a player can automate or repeatedly trigger raids, including with raid farms.

- Raid reputation must be tracked across repeated raid events in the same village.
- The activity-specific raid multiplier should decline sharply after repeated raids and may reach the 1% floor.
- A completed raid should count as one event for repetition tracking; individual waves, mobs, or repeated reward triggers must not each create fresh full-value raid rewards.
- The system should avoid allowing a raid farm to reset its multiplier by starting another raid immediately.
- Consider a longer recovery period for raid rewards than for ordinary activities, and/or a rolling time window or longer-term per-village raid history.
- Raid reward eligibility and contribution should be checked so that merely being nearby or allowing an automated farm to complete does not necessarily grant full reputation.
- The exact decay curve, recovery rate, event window, and contribution rules remain balance decisions to test in-game.

The 1% floor and strong raid-specific decay are design requirements; numerical thresholds and timing are not yet finalized.

## Addendum 27: Barracks and Garrison Board — revised building requirements

The barracks is an optional village structure, not a prerequisite for the expansion's core systems.

### Garrison Board block

- The **Garrison Board** is the functional anchor for garrison-management features.
- It is a craftable block that players can place; the player does not need to find or build a complete generated barracks structure to use the relevant functionality.
- The block can provide access to the garrison interface, including command authority, guard roster/initial-spawn information where appropriate, territory assignments, patrol configuration, and reputation standing.
- The exact method for associating a board with a village still needs technical design (for example, placement within a village's recognized area and association with that village identity).

### Optional barracks structure

- A barracks may generate as a village building and can give the village a more visible, thematic garrison-management location.
- The building is optional. Its absence must not disable guard management, reputation, territories, patrols, or other core expansion features.
- Do not require a large number of beds or add a bank of guard beds. This was considered too artificial and too far from vanilla Minecraft's village feel.
- The building should look and function like a plausible small village structure rather than a large barracks complex.

### Guard spawning and village population

- There is **no hard cap** on the number of guards a village can support.
- The barracks should affect only the **initial natural guard spawn count** for a village, not impose or increase a maximum guard capacity.
- Villages without a barracks retain the default guard-spawning behaviour.
- Guards should continue to be able to spawn at the town center as in the base/default behaviour.
- An optional barracks or other suitable optional building may provide additional or alternative spawn opportunities, but must not replace town-center spawning.
- The precise spawn bonus and how it combines with town-center spawning remain to be balanced and checked against the base mod's existing spawn logic.

## Addendum 28: Updated agreed decisions

- Reputation repetition multipliers may decay to a minimum of 1%.
- Raid reputation receives especially strong diminishing returns to prevent raid farms from generating effectively unlimited reputation.
- Keep the two-layer diminishing-return model: activity-specific repetition plus general village-help repetition.
- The barracks is optional and is not required for garrison functionality.
- The Garrison Board is a craftable, placeable block and is the functional access point for garrison-management features.
- Do not require multiple beds or a bed-based barracks mechanic.
- Villages have no hard cap on supported guards; the barracks only influences initial natural spawn count.
- Default town-center guard spawning remains available, with optional buildings able to supplement it rather than replace it.
