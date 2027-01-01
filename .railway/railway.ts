import { defineRailway, image, preserve, project, service, volume } from "railway/iac";

// Railway does not read this file when it deploys. See "Railway" in the README.
export default defineRailway(() => {
  // The database is here. With another name the plan replaces the volume and the data is lost.
  const data = volume("gramps-mcp-data", { region: "europe-west4-drams3a", sizeMB: 500 });

  const server = service("gramps-mcp", {
    // CI publishes the image from main once the tests pass, and Railway notices the new one itself
    source: image("ghcr.io/nixel2007/gramps-mcp:latest", { autoUpdates: { type: "patch" } }),
    healthcheck: "/actuator/health",
    healthcheckTimeout: 120,
    // Only one: the database is a file that a second copy cannot open
    replicas: { "europe-west4-drams3a": 1 },
    // Without a limit Java sees all the memory of the plan and may take it for the heap
    deploy: { limitOverride: { containers: { cpu: 2, memoryBytes: 1024 ** 3 } } },
    volumeMounts: { "/data": data },
    env: {
      APP_PUBLIC_URL: "https://${{RAILWAY_PUBLIC_DOMAIN}}",
      APP_DATA_DIR: "/data",
      // Railway mounts volumes for root
      RAILWAY_RUN_UID: "0",
      // Set in Railway and never written here
      APP_GRAMPS_URL: preserve(),
      APP_SECRET: preserve(),
    },
  });

  return project("gramps-mcp", { resources: [data, server] });
});
