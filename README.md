# Noxtone

Minimalist Free & Open Source (FOSS) Android music and music-video player licensed under the **GNU General Public License v3.0** (`LICENSE`).

## Automated APK Releases (GitHub Actions)

This repository includes `.github/workflows/release-apk.yml`, which automatically builds an installable APK and publishes a GitHub Release with a SHA-256 checksum.

### Publish a new release

```bash
git tag v1.0.0
git push origin v1.0.0
```

You can also run the workflow manually from the **Actions** tab (**Build & Release APK** -> **Run workflow**) with an optional `tag_name`. Pushes to `main` build and save the APK as a workflow artifact without creating a release.

### Optional GitHub Repository Secrets

Without any secrets, the workflow builds a debug-signed APK (`Noxtone-<version>-debug.apk`).

To publish a production-signed release APK (`Noxtone-<version>.apk`), add these secrets in **Settings -> Secrets and variables -> Actions**:

| Secret | Description |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded `.jks` upload keystore (with alias `upload`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password |
| `GOOGLE_SERVICES_JSON` | Optional contents of `app/google-services.json` if not committed |

## License

GNU General Public License v3.0 — see [LICENSE](LICENSE).
