# GitHub web upload batches

The GitHub "Upload files" page accepts at most 100 files per drop. This repository has more than 100 files because of `build-assets/` (12 animals × 9 files). Upload in this order, committing after each batch.

## Batch 1 — everything except `build-assets/` (docs, source, tools, sounds, beta source)

Upload all files and folders at the repository root **except** the `build-assets` folder:

- `.gitignore`, `README.md`, `LICENSE`, `CREDITS-LICENSE.txt`, `CHANGELOG.md`, `UPLOAD-BATCHES.md`
- `mod.json`, `wildlife.properties`, `build.sh`
- `src/`, `beta/`, `tools/`, `sound/`

Do not include `node_modules/` if you installed the optional Node tools locally (`tools/.gitignore` / root `.gitignore` already skip it).

## Batch 2 — first six animals

Upload the folders:

- `build-assets/animals/bat/`
- `build-assets/animals/cow/`
- `build-assets/animals/crow/`
- `build-assets/animals/deer/`
- `build-assets/animals/fish/`
- `build-assets/animals/fox/`

(54 files.)

## Batch 3 — remaining six animals

Upload the folders:

- `build-assets/animals/hare/`
- `build-assets/animals/manta/`
- `build-assets/animals/moose/`
- `build-assets/animals/pig/`
- `build-assets/animals/reindeer/`
- `build-assets/animals/shark/`

(54 files.)

Each file in this repository is well under GitHub's 25 MB per-file web-upload limit.
