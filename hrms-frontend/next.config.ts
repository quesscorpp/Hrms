import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  // Builds a self-contained server in .next/standalone (used by the Docker image for ECS).
  output: "standalone",
};

export default nextConfig;
