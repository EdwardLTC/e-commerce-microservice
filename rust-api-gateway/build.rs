use std::env;
use std::fs;
use std::path::PathBuf;

fn main() {
    // Resolve the proto directory relative to the project root
    let manifest_dir = env::var("CARGO_MANIFEST_DIR").unwrap();
    let proto_dir = PathBuf::from(&manifest_dir)
        .parent()
        .expect("Failed to find project root")
        .join(".proto");

    let user_proto = proto_dir.join("User.proto");
    let wallet_proto = proto_dir.join("Wallet.proto");
    let product_proto = proto_dir.join("Product.proto");
    let order_proto = proto_dir.join("Order.proto");
    let inventory_proto = proto_dir.join("Inventory.proto");

    let proto_path = proto_dir.to_str().unwrap();

    // Create output directories
    fs::create_dir_all("src/proto/user").unwrap();
    fs::create_dir_all("src/proto/wallet").unwrap();
    fs::create_dir_all("src/proto/product").unwrap();
    fs::create_dir_all("src/proto/order").unwrap();
    fs::create_dir_all("src/proto/inventory").unwrap();

    // Generate User service stubs
    tonic_prost_build::configure()
        .build_client(true)
        .build_server(false)
        .out_dir("src/proto/user")
        .compile_protos(&[user_proto.to_str().unwrap()], &[proto_path])
        .expect("Failed to compile User proto");

    // Generate Wallet service stubs
    tonic_prost_build::configure()
        .build_client(true)
        .build_server(false)
        .out_dir("src/proto/wallet")
        .compile_protos(&[wallet_proto.to_str().unwrap()], &[proto_path])
        .expect("Failed to compile Wallet proto");

    // Generate Product service stubs
    tonic_prost_build::configure()
        .build_client(true)
        .build_server(false)
        .out_dir("src/proto/product")
        .compile_protos(&[product_proto.to_str().unwrap()], &[proto_path])
        .expect("Failed to compile Product proto");

    // Generate Order service stubs
    tonic_prost_build::configure()
        .build_client(true)
        .build_server(false)
        .out_dir("src/proto/order")
        .compile_protos(&[order_proto.to_str().unwrap()], &[proto_path])
        .expect("Failed to compile Order proto");

    // Generate Inventory service stubs
    tonic_prost_build::configure()
        .build_client(true)
        .build_server(false)
        .out_dir("src/proto/inventory")
        .compile_protos(&[inventory_proto.to_str().unwrap()], &[proto_path])
        .expect("Failed to compile Inventory proto");

    println!("cargo:rerun-if-changed=build.rs");
    println!("cargo:rerun-if-changed={}", user_proto.display());
    println!("cargo:rerun-if-changed={}", wallet_proto.display());
    println!("cargo:rerun-if-changed={}", product_proto.display());
    println!("cargo:rerun-if-changed={}", order_proto.display());
    println!("cargo:rerun-if-changed={}", inventory_proto.display());
}
