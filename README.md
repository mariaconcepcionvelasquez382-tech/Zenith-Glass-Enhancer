# Zenith Glass Enhancer

Independent Morphe patch project for visual and lyrics improvements intended for Zenith.

## Planned patches

- **Karaoke Enhancer:** improve the presentation of synchronized lyrics with an Apple Music-inspired word-highlight experience. Translation and romanization already provided by Zenith should remain available. Word-level highlighting will only be used when the lyrics source provides sufficiently precise timestamps.
- **Thicker Volume:** explore a thicker, rounded, Liquid Glass-inspired volume control while preserving the app's existing audio and volume behavior.

These patches are a work in progress. Compatibility and runtime behavior must be verified before any patch is described as ready.

## Development

- Development work is done on the `dev` branch.
- This repository is an independent community project and is not affiliated with or endorsed by Zenith or Morphe.
- Follow the Morphe patcher documentation: https://github.com/MorpheApp/morphe-patcher
- Build locally with `./gradlew buildAndroid`; the bundle is generated under `patches/build/libs/`.

## License

This project follows the GNU General Public License v3.0. See [LICENSE](LICENSE).
