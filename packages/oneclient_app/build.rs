fn main() {
    #[cfg(windows)]
    {
        let mut res = winresource::WindowsResource::new();
        res.set_icon("icons/icon.ico");

        let version = env!("CARGO_PKG_VERSION");
        res.set("CompanyName", "Arete Client");
        res.set("ProductName", "Arete Client");
        res.set("FileDescription", "Arete Client");
        res.set(
            "LegalCopyright",
            "GPL-3.0-only, based on OneLauncher by Polyfrost",
        );
        res.set("OriginalFilename", "arete-client.exe");
        res.set("InternalName", "arete-client");
        res.set("FileVersion", version);
        res.set("ProductVersion", version);

        res.compile()
            .expect("failed to embed Windows icon resource");
    }
}
