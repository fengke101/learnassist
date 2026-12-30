import fs from 'node:fs'
import path from 'node:path'

// 安卓安装包不携带浏览器端本地推理运行时（约 120MB）；本地模型为可选能力，手机端可走服务端模型。
const dist = path.resolve(process.cwd(), 'dist-mobile')
for (const name of ['ort', 'tesseract']) {
  fs.rmSync(path.join(dist, name), { recursive: true, force: true })
}
console.log('[mobile] removed ort/ and tesseract/ from dist-mobile')
