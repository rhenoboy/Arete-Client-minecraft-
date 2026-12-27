# Contributing

Bugs and ideas are welcome in the [issues](https://github.com/rhenoboy/Arete-Client-minecraft-/issues).

To change the code:

1. Install Rust with [rustup](https://rustup.rs). The [README](README.md#build-it-yourself) lists what else you need.
2. Run the app with `cargo run -p oneclient_app`.
3. Run `cargo fmt`, `cargo clippy` and `cargo test --workspace` before you open a pull request.

The crates keep their upstream names (`oneclient_*`), so that fixes from
[OneLauncher](https://github.com/Polyfrost/OneLauncher) are easy to bring over.
By contributing you agree that your work is shared under GPL-3.0-only.
