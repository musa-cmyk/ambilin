//! Ambilin's laptop engine, shared by the Tauri app. No web server: the window calls `App::api`.
pub mod app;
pub mod config;
pub mod diag;
pub mod engine;
pub mod semver;
pub mod standar;
pub mod store;
pub mod threads;
pub mod updater;
pub mod util;

pub use app::App;
pub use engine::Tools;
