// 只转码部署包的静态资源，原始插画留给本地课堂版。
const fs = require('node:fs');
const path = require('node:path');
const home = require('node:os').homedir();
const runtime = path.join(home, '.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/sharp');
const sharp = require(fs.existsSync(runtime) ? runtime : 'sharp');
sharp(process.argv[2]).webp({quality: 85, effort: 5}).toFile(process.argv[3])
  .catch(e => {console.error(e.message); process.exitCode = 1;});
