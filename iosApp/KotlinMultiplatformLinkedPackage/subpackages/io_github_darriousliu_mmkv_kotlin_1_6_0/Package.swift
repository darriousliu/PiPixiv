// swift-tools-version: 5.9
import PackageDescription
let package = Package(
  name: "io_github_darriousliu_mmkv_kotlin_1_6_0",
  platforms: [
    .iOS("15.0")
  ],
  products: [
    .library(
      name: "io_github_darriousliu_mmkv_kotlin_1_6_0",
      type: .none,
      targets: ["io_github_darriousliu_mmkv_kotlin_1_6_0"]
    )
  ],
  dependencies: [
    .package(
      url: "https://github.com/Tencent/MMKV.git",
      from: "2.5.0"
    )
  ],
  targets: [
    .target(
      name: "io_github_darriousliu_mmkv_kotlin_1_6_0",
      dependencies: [
        .product(
          name: "MMKV",
          package: "MMKV"
        )
      ]
    )
  ]
)
