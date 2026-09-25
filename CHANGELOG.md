# Changelog

## 2.0.0 (2026-09-25)

First public release of the 2.x line.

- Everything runs on the main thread in response to player actions. The packet listener of 1.0 is gone.
- Projectile hits inside foreign regions are cancelled, which closes shooting over a fence.
- Tree growth from bone meal that crosses into a foreign region is cancelled.
- Item classification is cached per `Material`.
- `dry-run` mode, `fail-open` switch and `/mcg check`.
