fastlane documentation
----

# Installation

Make sure you have the latest version of the Xcode command line tools installed:

```sh
xcode-select --install
```

For _fastlane_ installation instructions, see [Installing _fastlane_](https://docs.fastlane.tools/#installing-fastlane)

# Available Actions

## Android

### android bundle

```sh
[bundle exec] fastlane android bundle
```

Build a signed release App Bundle (.aab)

### android metadata

```sh
[bundle exec] fastlane android metadata
```

Upload Play Store listing text and images (no binary)

### android internal

```sh
[bundle exec] fastlane android internal
```

Build release .aab and upload to the internal testing track

### android release

```sh
[bundle exec] fastlane android release
```

Build release .aab, upload to production, and send for review

----

This README.md is auto-generated and will be re-generated every time [_fastlane_](https://fastlane.tools) is run.

More information about _fastlane_ can be found on [fastlane.tools](https://fastlane.tools).

The documentation of _fastlane_ can be found on [docs.fastlane.tools](https://docs.fastlane.tools).
