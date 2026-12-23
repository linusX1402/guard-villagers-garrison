# Releasing

For maintainers. Releases are automated with [Release Please](https://github.com/googleapis/release-please) and `.github/workflows/release.yml`.

## Version scheme

- The mod version is semver, kept in `gradle.properties` (`mod_version`) and `version.txt`.
- The release name and jar use the Minecraft version as a prefix: `26.4.1-0.1.0`, jar `guardvillagersgarrison-26.4.1-0.1.0.jar`.
- The git tag is `v0.1.0`. The version inside `neoforge.mods.toml` stays `0.1.0`.
- In 0.x: `feat` bumps the minor version, `fix` the patch version, a breaking change the minor version too.
- To change the Minecraft version, edit `minecraft_version` and the ranges in `gradle.properties` in a normal PR. Release names follow automatically.

## Release flow

1. Merge feature PRs into `dev` (squash, Conventional Commit title).
2. Open a PR `dev` to `main` and merge it with a **merge commit**, never squash. Release Please needs the individual commits. The PR title must still be a Conventional Commit, e.g. `chore: release dev into main`, because the `pr-title` check runs on PRs to `main`. The title does not affect the version.
3. Release Please opens or updates a PR titled `chore(main): release X.Y.Z`. It only does so when there are `feat`, `fix`, `perf` or `revert` commits since the last release.
4. Merge the release PR. The workflow then tags `vX.Y.Z`, builds the jar, attaches it to the GitHub Release, renames the release to `<mc>-<modver>`, and uploads to CurseForge if it is configured.
5. The workflow opens a PR `main` to `dev` (`chore: back-merge vX.Y.Z into dev`). Merge it with a **merge commit**, never squash, or `main` and `dev` diverge.

### First release

The first release is pinned to 0.1.0 by a `Release-As: 0.1.0` footer at the end of the setup commit message (not by the config). Release Please honours the footer once.

When the setup PR is squash-merged into `dev`, the squash commit message must keep the `Release-As: 0.1.0` footer. Check the message box before confirming the merge. The footer must be the last paragraph, separated by a blank line.

## Bot PRs and checks

PRs opened with the built-in `GITHUB_TOKEN` (the release PR and the back-merge PR) do not start other workflows. The required checks `build` and `pr-title` never report on them.

For now the admin merges these two PRs using the ruleset bypass.

Optional later improvement: create a fine-grained personal access token for this repo (Contents, Issues and Pull requests: read and write) and store it as the secret `RELEASE_PLEASE_TOKEN`. The workflow prefers it over `GITHUB_TOKEN`, so the checks run on bot PRs.

## Repo settings

- Actions must be allowed to create pull requests (Settings, Actions, General, "Allow GitHub Actions to create and approve pull requests").
- Do not enable "Automatically delete head branches". It would delete `dev` and `main` heads after their PRs.

### Branch protection (apply when the repo goes public)

GitHub refuses rulesets on a private repo on the Free plan, so `main` and `dev` are not protected yet. The ruleset bodies are kept in `.github/rulesets/`. Each one requires a PR, the checks `build` and `pr-title`, blocks force pushes and deletion, and lets the repository admin bypass (needed for the bot PRs above). Once the repo is public (or on Pro), apply them:

```sh
gh api -X POST repos/linusX1402/guard-villagers-garrison/rulesets --input .github/rulesets/ruleset-main.json
gh api -X POST repos/linusX1402/guard-villagers-garrison/rulesets --input .github/rulesets/ruleset-dev.json
```

## CurseForge

Until these are set, releases still happen on GitHub and the upload step is skipped.

1. Create the project on CurseForge. Logo: `docs/assets/logo.png` (512x512). Set the category, license MIT and the source link.
2. Find the project ID in the "About Project" sidebar of the project page.
3. Create an upload API token at https://legacy.curseforge.com/account/api-tokens.
4. Set the variable and the secret:
   ```
   gh variable set CURSEFORGE_PROJECT_ID --body <id>
   gh secret set CURSEFORGE_TOKEN
   ```
   Do not pass the token with `--body` on the command line. Paste it at the prompt.

The workflow sends loader NeoForge, the game version from `gradle.properties`, Java 25, and Guard Villagers as a required dependency (slug `guard-villagers`). Values to confirm on the first real upload: `game-versions` (`26.4.1`, the new 26.x naming), `java` (`25`; CurseForge may not list it yet, and if it errors, drop the `java` input) and the dependency slug `guard-villagers` (must match the CurseForge slug). The channel is `beta` while the major version is 0 and `release` from 1.0.0.

If the upload fails because CurseForge does not know the game version yet, upload that jar by hand and rerun later. The upload via mc-publish is unverified until the first real release. A fallback is to replace it with a `curl` call to the CurseForge upload API.
