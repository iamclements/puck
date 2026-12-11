# Tools

Development scripts. None of these are needed to build or run the app.

## Conformance vectors

The protocol module's crypto and serialization are validated byte-for-byte
against output from [pyatv](https://github.com/postlund/pyatv), a reference
implementation known to interoperate with real hardware. Writing these layers
against a spec alone is how subtle interop bugs get shipped.

```bash
python -m venv venv && ./venv/bin/pip install pyatv
./venv/bin/python tools/generate_vectors.py       > protocol/src/test/resources/vectors.json
./venv/bin/python tools/generate_plist_vectors.py > protocol/src/test/resources/plistvectors.json
./gradlew :protocol:test
```

The committed vectors are the ones the test suite runs against; regenerate them
only if you intend to review the diff.

## Icons and store assets

- `generate_icon.py` emits the adaptive-icon vector drawable and an equivalent
  SVG (`tools/icon_check.svg`). Android vector XML cannot be previewed directly,
  so rendering the SVG is how the shipped drawable gets visually verified.
- `preview_icon.py` renders launcher-icon colour and mask previews to
  `tools/icon_preview.png` (requires Pillow).
- `generate_app_icons.py` generates the bundled 5:3 vector drawables for Apple's
  built-in tvOS apps (`ic_app_*.xml`).
- `generate_store_assets.py` builds the 512×512 store icon, 1024×500 feature
  graphic, and ordered screenshots under `fastlane/metadata/android/en-US/images/`
  from Puck's bundled fonts and `docs/screenshots/` (requires Pillow).

```bash
python3 tools/generate_icon.py
python3 tools/generate_store_assets.py
```

## Release tooling

Used by the GitHub workflows; all can be run locally.

- `tag_dev.sh` tags the tip of `dev` as `dev-N` and pushes the tag to cut a
  Puck Dev pre-release (`tools/tag_dev.sh --dry` to preview).
- `check_release.py` guards a production tag before anything is built: it must
  be `vX.Y.Z`, on `main`, equal to `versionName`, with a higher `versionCode`
  than the previous release. `TAG=v1.4.2 python3 tools/check_release.py`
- `release_notes.py` builds a GitHub release body from Conventional Commits
  since the previous `v*` tag (dev pre-release tags are ignored). It reads the
  `TAG` and `REPO` environment variables.

See [`docs/RELEASING.md`](../docs/RELEASING.md) for how they fit the pipeline.

