# MonetSU downstream policy

These instructions apply to forks, modified builds, repackaging and any work that merges MonetSU code into another repository.

- Keep **MonetCarlos** as the original MonetSU author and retain **https://github.com/monetcarlos2026/MonetSU** as the original source repository in the README and applicable distribution credits. Preserve the relevant `NOTICE` entries. Downstream authors and repositories may be credited separately.
- The first numeric segment of a downstream version must be at or below the official limit in `gradle/version-policy.gradle`. For `46.26.1227`, compare `46`, the segment before the first dot. At a limit of `46`, reject `47.x.x` in the build configuration and public release labels.
- When merging, rebasing, renaming or building a derivative, preserve this file, attribution and the Gradle version check. Check the proposed version and attribution before committing or packaging. Stop and flag a violation for correction. Only the official MonetSU maintainer can set a new upstream ceiling.
