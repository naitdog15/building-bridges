# DEV_JARS — building-bridges

These jars are gitignored local dependencies. Copy them into `run/mods_raw/` before building.
See `../../_tools/workspace-build.ps1` (to be added) and `MIGRATION_MAP.md` section 4.

Packaged-runtime selector note (2026-10-16): for third-party vanilla overrides whose
selectors are absent from the generated refmap, use both readable and SRG method
names with `remap = false`. The readable name supports ForgeGradle runs; the SRG
name supports packaged Forge clients. Keep `remap = true` on nested vanilla
`@At` invocation targets when those still need refmap translation. A successful
compile alone does not validate these selectors; run the packaged `_dev-env`
smoke test after changes.

| filename | scope | source location | sha256 |
|---|---|---|---|
| notminelegacy-1.0.0.jar | compile, runtime (mandatory) | `../../_tools/built-jars/` | 55b112e5f56132e82847bff0804365901d9dff10bc7c89e3688beb871426a6ea |
| whatremains-1.0.0.jar | compile, runtime (mandatory — migration deviation, Sol F2) | `../../_tools/built-jars/` | 473fa1e2ce550502f7304fd22f8b86478612c3a5760351b4d6aea38e82472778 |
| noaddedsugar-1.0.0.jar | compileOnly (optional coupling) | `../../_tools/built-jars/` | 41e1cd1d6880bb4a86e2f5a159215a1f5c029c22df929bb98398eb6071904b68 |
| overdueoverhauls-1.0.0.jar | compileOnly (optional coupling) | `../../_tools/built-jars/` | 5639e324fd2bc9ba6c9557ea9123b8950694a81ef8250c08e9b09db048b2c461 |
| remnantstars-1.0.0.jar | compileOnly (optional coupling — compile-time cycle with this module, Sol F1) | `../../_tools/built-jars/` | a5c1c947b2595b04b96f8405533fa3f4ac04e868475fed4646e5ac69927c21c0 |
| aether-1.20.1-1.5.2-neoforge.jar | compile | original workspace `run/mods_raw/` (`C:/Users/Nathan/Documents/Minecraft/Temog3Workspace/temog-port/modern_1.20.1/run/mods_raw/`) or `run_cached/mods_raw` | 5cb64ab1f27e78e8338fe67f9c766578904aad9bc1f8bcc90f306ea52aea3fc5 |
| curios-forge-5.14.1+1.20.1.jar | compile (Aether gloves API, for the Deep Aether x Overdue Overhauls Reach merge) | `../../_dev-env/mods/` | 1e817919a35b37cf30524aaec73f0ca5130452f23f168f844854df282eb8e51f |
| VanillaBackport-forge-1.20.1-1.2.1.jar | compile | `../../_dev-env/mods/` (staged 2026-10-24) | 4a21209a034466f83eb1fcde3e0dff9c6aa17a6ad15889bb57561bfcd3e90b4b |
| Platform-forge-1.20.1-1.4.1.jar | compile (mandatory dep of VanillaBackport 1.2.1, platform [1.4,)) | `../../_dev-env/mods/` (staged 2026-10-24) | a6822a35a4fddc7aa13f00066fb97b9766add1627f557eb9895788bfea81ce5f |
| alexsmobs-1.22.9.jar | compile | original workspace `run/mods_raw/` or `run_cached/mods_raw` | 16bc5bcc19db9029c24f951346ec71098e6f5b0afef96e61894a2e9407aad37c |
| citadel-2.6.3-1.20.1.jar | compile (Alex's Mobs pairs with Citadel) | original workspace `run/mods_raw/` or `run_cached/mods_raw` | 56c7ab87348a5292583aac787b6cf11b5193e77f02af1d17ea75a96f8640b3ce |
| naturalist-5.0pre4+forge-1.20.1.jar | compile | modrinth.com/mod/naturalist (updated 2026-09-11, was 5.0pre5) | 867c552a388691d8571d88609a93f757b14075838cfbf1d8484a60f392130903 |
| jei-1.20.1-forge-15.20.0.112.jar | compile (client) | original workspace `run/mods_raw/` or `run_cached/mods_raw` | 2d3a86f503dbde51afa5142951525c37e227016ce8d9e7dfd10bbdd9233f0204 |
| Quark-4.0-462.jar | compile | original workspace `run/mods_raw/` or `run_cached/mods_raw` | c90b96f049d92825c4a103721988c80d72e5ad380d17be46a0f53e114874c478 |
| Zeta-1.0-31.jar | compile (Quark dependency) | original workspace `run/mods_raw/` or `run_cached/mods_raw` | cd1786902a79434f8fd762d741019d9c8a79725fef7e30a89c153c934e1e6a9e |
| Jade-1.20.1-Forge-11.13.2.jar | compile (client) | original workspace `run/mods_raw/` or `run_cached/mods_raw` | 31949971a7a8d5a5bc95ad9d400cbedfd2d65ffbfb3cea7c0b2fa3b47431a0a5 |
| geckolib-forge-1.20.1-4.8.2.jar | compile | original workspace `run/mods_raw/` or `run_cached/mods_raw` | a2e4bcc986ce360f4e85d545a86b04c8c9350543ebd17069b6a44c0a8939ffdc |
| legendarysurvivaloverhaul-1.20.1-2.4.6.jar | compile (LSO bridge, ABI-pinned to exactly 2.4.6) | already staged in this repo at `reference/legendarysurvivaloverhaul-1.20.1-2.4.6.jar` (gitignored) | c5be13a9d49a96e9e098dcaff4cca1b62675b0c899498004bd48313667942be9 |
| ntrials-1.8.0.jar | dev runtime only (Nekoma's Fixed x New Trials bridges) | `../../_dev-env/mods/` | 18ce023fb0688ea2a8c360f4039674f1c3f580db1780580a4ebe22ca89e0eb19 |
| nekomasfixed-0.5.2-1.20.1-all.jar | dev runtime only (all four Nekoma's Fixed bridges) | `../../repos/nekomas-fixed/build/libs/` | 2435db44db8a29f7cc7a1cd0d4e2c7030ba1789048fa61d52df9da7c8b3c0a8e |

Notes:
- Sibling jars (notminelegacy, whatremains, noaddedsugar, overdueoverhauls, remnantstars) are
  produced by building the sibling repo and are consumed via the retained `run/mods_raw` staging
  machinery under deterministic `<modid>-1.0.0.jar` coordinates (MIGRATION_MAP.md §4).
- 2026-08-31 bootstrap note: the initial compile gate ran with `notminelegacy-1.0.0.jar` from
  `_tools/built-jars/` and the other four siblings from `_tools/seed-jars/` (golden monorepo
  builds @1cedd534 — the bootstrap that breaks the BB↔NAS and BB↔RS compile cycles). Later the
  same day the sibling repos published real artifacts, so all five staged jars were swapped to
  `_tools/built-jars/` copies (hashes above) and compile+build were re-run against them.
- `notminelegacy` and `whatremains` are `mandatory=true` in this module's `mods.toml` — a dev run
  will fail dependency resolution without them staged. All other sibling/third-party jars above are
  optional (`compileOnly` against staged jars) — the module runs without them, minus the
  corresponding bridge.
- `ntrials-1.8.0.jar` and `nekomasfixed-0.5.2-1.20.1-all.jar` are staged for the dev RUN classpath
  only — there is no `compileOnly` line for either, and there must not be: nothing in the Nekoma's
  Fixed bridges imports an `ntrials` or `nekomasfixed` type (all cross-mod handles are resolved by
  `ResourceLocation`, and the hollow-log mixin targets its class by name with `remap = false`). The
  only third-party import in that feature set is Quark's `ICrawlSpaceBlock`, already covered by the
  existing `Quark-4.0-462.jar` compile line.
- Stage the Nekoma's Fixed **`-all`** jar and never the plain `nekomasfixed-0.5.2-1.20.1.jar`
  alongside it. Two reasons: the `-all` jar embeds the MixinExtras that Nekoma's Fixed needs at
  runtime, and `parseRunModsJarToCoords` reduces BOTH filenames to the same artifact name
  (`nekomasfixed-0.5.2`, differing only in version) — `runModsDeps` is keyed on that name, so
  staging both would publish one coordinate while `runModsForDev` still put both jars on the run
  classpath, and FML would reject the duplicate mod id.
- MixinExtras is NOT a local jar dependency for this module — it is pulled via Maven coordinates
  (compileOnly + annotationProcessor) per MIGRATION_MAP.md §2.
