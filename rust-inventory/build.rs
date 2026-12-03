use std::env;
use std::fs;
use std::path::PathBuf;

fn main() {
    let manifest_dir = env::var("CARGO_MANIFEST_DIR").unwrap();
    let proto_dir = PathBuf::from(&manifest_dir)
        .parent()
        .expect("Failed to find project root")
        .join(".proto");

    let inventory_proto = proto_dir.join("Inventory.proto");
    let proto_path = proto_dir.to_str().unwrap();

    fs::create_dir_all("src/proto").unwrap();

    tonic_prost_build::configure()
        .build_client(false)
        .build_server(true)
        .out_dir("src/proto")
        .compile_protos(&[inventory_proto.to_str().unwrap()], &[proto_path])
        .expect("Failed to compile Inventory.proto");

    println!("cargo:rerun-if-changed=build.rs");
    println!("cargo:rerun-if-changed={}", inventory_proto.display());
}
