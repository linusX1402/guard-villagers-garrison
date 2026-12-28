# Contributing

Thanks for helping. This page covers how to report problems and how to send code.

## Before you report

- Search the [existing issues](https://github.com/linusX1402/guard-villagers-garrison/issues) first.
- Use the latest version of the mod and of Guard Villagers.
- If you can, reproduce the problem with only this mod and Guard Villagers installed.
- One problem per issue.

## Bug reports

Use the bug report form. A good report has:

- The mod version (for example `26.4.1-0.1.0`), Minecraft, NeoForge and Guard Villagers versions.
- What happened, what you expected, and the steps to reproduce it.
- `logs/latest.log`, or the crash report from `crash-reports/`. Upload it to https://mclo.gs or a gist and paste the link. Do not paste huge logs inline.

## Feature requests

Use the feature request form. Describe the problem first, then your idea. Alternatives you considered help too.

## Questions

Ask in [Discussions](https://github.com/linusX1402/guard-villagers-garrison/discussions), not in issues.

## Development

Needs JDK 25.

```
./gradlew build              # jar in build/libs, runs unit tests
./gradlew runGameTests       # all game tests (sources in src/gametest, not in the jar)
./gradlew runClient
```

### Branches

- Branch from `dev` and open your pull request against `dev`.
- `main` is the live, released code. It only receives `dev` and release PRs.

### Pull request titles

Titles follow [Conventional Commits](https://www.conventionalcommits.org/): `type: short description`.

| Type | Use for |
|---|---|
| `feat` | a new feature (minor bump) |
| `fix` | a bug fix (patch bump) |
| `perf` | a performance improvement |
| `revert` | reverting an earlier change |
| `docs`, `chore`, `ci`, `build`, `test`, `refactor`, `style` | no release by themselves |

Examples: `feat: add patrol pairs`, `fix: keep guards on their post after reload`.
A breaking change uses `!`, for example `feat!: change the territory format`.

Pull requests are squash-merged, so the title becomes the commit message. The release PR from `dev` to `main` also needs a Conventional Commit title (e.g. `chore: release dev into main`), but it is merged with a merge commit. Release Please builds the version and changelog from these titles.

### Rules

- CI must be green: the `build` and `pr-title` checks.
- Keep pull requests focused.
- Do not edit `CHANGELOG.md`, `version.txt` or `mod_version` by hand. Release Please does that.
- Textures must be original. Never copy Guard Villagers assets.

## License

Contributions are under the [MIT license](LICENSE).
