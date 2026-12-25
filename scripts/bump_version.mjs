import { readFileSync, writeFileSync } from "node:fs";

const nextVersion = process.argv[2];
if (!nextVersion) {
  console.error("Usage: node scripts/bump_version.mjs <semver>");
  process.exit(1);
}

const gradlePath = new URL("../app/build.gradle.kts", import.meta.url);
let content = readFileSync(gradlePath, "utf8");

const codeMatch = content.match(/versionCode\s*=\s*(\d+)/);
if (!codeMatch) {
  throw new Error("versionCode not found in app/build.gradle.kts");
}
const nextCode = Number(codeMatch[1]) + 1;

content = content
  .replace(/versionCode\s*=\s*\d+/, `versionCode = ${nextCode}`)
  .replace(/versionName\s*=\s*"[^"]+"/, `versionName = "${nextVersion}"`);

writeFileSync(gradlePath, content, "utf8");
console.log(`Updated app/build.gradle.kts -> versionName=${nextVersion}, versionCode=${nextCode}`);
