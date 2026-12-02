# Showcase automation

The Python clients drive an already running Android emulator or iOS Simulator
session using the same [ui-test-actions v4.4.2](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v4.4.2)
commit as its server, `8d1fdc28f271bcc12778255d803723ab76a0c033`. Both apps use
`io.github.apdelrahman1911.nativecmpkit.sample`. The shared Xcode scheme and
framework are named `NativeCmpKit`.

Use a session configured by the runner operator for this sample build. The
existing `build-native-libs.yml` automation profiles run standalone journeys with
their own pins. The migration and qualification matrix is in the
[port record](../../docs/development/showcase-port-20261202.md).

## Drive a session

Set `UITA_CLIENT` to the pinned SDK checkout, `SHOWCASE_CONNECTION` to the
runner's connection JSON and `SHOWCASE_TOKEN_FILE` to the private token file.
Keep these files outside the repository. Pass `--access-file` when the session
operator supplies a private access file. Use a unique `SHOWCASE_OUTPUT`
directory for each run and attempt. Seed the renamed synthetic fixtures in
[fixtures](../fixtures) when testing the document or image picker.

```sh
python3 -B showcase/automation/check_dispatch.py --client-dir "$UITA_CLIENT"

python3 -B showcase/automation/smoke.py \
  --client-dir "$UITA_CLIENT" --connection "$SHOWCASE_CONNECTION" \
  --token-file "$SHOWCASE_TOKEN_FILE" --platform android \
  --output "$SHOWCASE_OUTPUT/smoke"

python3 -B showcase/automation/tour.py \
  --client-dir "$UITA_CLIENT" --connection "$SHOWCASE_CONNECTION" \
  --token-file "$SHOWCASE_TOKEN_FILE" --platform android \
  --device api35-phone --output-root "$SHOWCASE_OUTPUT"

python3 -B showcase/automation/functional.py \
  --client-dir "$UITA_CLIENT" --connection "$SHOWCASE_CONNECTION" \
  --token-file "$SHOWCASE_TOKEN_FILE" --platform android \
  --device api35-phone --output-root "$SHOWCASE_OUTPUT"
```

Use `api35-tablet` for Android tablets. Use `iphone-simulator` or
`ipad-simulator` with `--platform ios`. `functional.py --only` accepts
comma-separated flow IDs. Review the JSON after execution for passed, failed
and blocked assertions. Use `record.py` for reviewed captures and
`record_functional.py` for reviewed assertions. Both take the platform, hosted
run, attempt and job. Keep each capture in its run directory.

## Validate the contract

```sh
python3 -B showcase/generate_coverage.py
python3 -B showcase/audit_public_api.py
python3 -B showcase/automation/check_flows.py
python3 -B showcase/automation/check_coverage.py
python3 -B -m unittest discover -s showcase
```

The coverage generator preserves recorded evidence and the API auditor writes a
source inventory. Review the underlying declaration for Kotlin visibility and
target-specific behavior.
