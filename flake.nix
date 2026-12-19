{
  description = "Celebrate Today for Android - dev shell (JDK, Android SDK, adb, scrcpy)";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    flake-utils.url = "github:numtide/flake-utils";
  };

  outputs =
    { nixpkgs, flake-utils, ... }:
    flake-utils.lib.eachSystem [ "x86_64-linux" ] (
      system:
      let
        pkgs = import nixpkgs {
          inherit system;
          config = {
            allowUnfree = true;
            android_sdk.accept_license = true;
          };
        };

        # Keep in step with compileSdk in app/build.gradle.kts and AGP 8.11's default build-tools.
        buildTools = "35.0.0";
        sdk = pkgs.androidenv.composeAndroidPackages {
          platformVersions = [ "36" ];
          buildToolsVersions = [ buildTools ];
          includeEmulator = false;
          includeSystemImages = false;
        };
        sdkRoot = "${sdk.androidsdk}/libexec/android-sdk";
      in
      {
        devShells.default = pkgs.mkShell {
          packages = [
            pkgs.jdk17
            pkgs.android-tools # adb
            pkgs.scrcpy
            sdk.androidsdk
          ];

          JAVA_HOME = "${pkgs.jdk17}";
          ANDROID_HOME = sdkRoot;
          ANDROID_SDK_ROOT = sdkRoot;
          shellHook = ''
            # AGP's aapt2 from Maven is a dynamically linked binary that does not run on NixOS;
            # use the one from the Nix-built SDK instead. Added to any GRADLE_OPTS already set.
            export GRADLE_OPTS="$GRADLE_OPTS -Dorg.gradle.project.android.aapt2FromMavenOverride=${sdkRoot}/build-tools/${buildTools}/aapt2"
          '';
        };
      }
    );
}
