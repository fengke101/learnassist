import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const scriptDir = path.dirname(fileURLToPath(import.meta.url))
const desktopDir = path.resolve(scriptDir, '..')
const repoDir = path.resolve(desktopDir, '..')
const workspaceDir = path.resolve(repoDir, '..')

function arg(name, fallback) {
  const idx = process.argv.indexOf('--' + name)
  if (idx >= 0 && process.argv[idx + 1]) return process.argv[idx + 1]
  return fallback
}

const isWin = process.platform === 'win32'
const jdkDir = arg('jdk', process.env.JDK_HOME || process.env.JAVA_HOME || 'D:/java/java17')
const jarPath = arg('jar', path.join(repoDir, 'backend', 'target', 'learnassist-backend-0.1.0-SNAPSHOT.jar'))
const pgJarPath = arg('pg-jar', path.join(desktopDir, 'vendor', 'zp.jar'))
const vectorZipPath = arg('vector-zip', path.join(desktopDir, 'vendor', 'vector-pg16.zip'))
const modelsDir = arg('models', path.join(repoDir, 'backend', 'data', 'models'))
const outDir = arg('out', path.join(desktopDir, 'runtime'))

function fail(msg) {
  console.error('[prepare-runtime] ' + msg)
  process.exit(1)
}

function mustExist(p, label) {
  if (!fs.existsSync(p)) fail('缺少' + label + '：' + p)
}

function run(cmd, args, label) {
  const r = spawnSync(cmd, args, { stdio: ['ignore', 'pipe', 'pipe'], encoding: 'utf8', windowsHide: true })
  if (r.status !== 0) {
    console.error('[' + label + '] 失败，exit=' + r.status)
    if (r.stdout) console.error(r.stdout.slice(-2000))
    if (r.stderr) console.error(r.stderr.slice(-2000))
    process.exit(1)
  }
  return r.stdout || ''
}

function dirSize(dir) {
  let total = 0
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name)
    total += e.isDirectory() ? dirSize(p) : fs.statSync(p).size
  }
  return total
}

function sha256(file) {
  return crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex')
}

mustExist(jdkDir, 'JDK 目录')
mustExist(jarPath, '后端 jar')
mustExist(pgJarPath, 'PostgreSQL 便携包（zonky jar）')
mustExist(vectorZipPath, 'pgvector Windows 包')
mustExist(modelsDir, '本地模型目录')

const jlink = path.join(jdkDir, 'bin', isWin ? 'jlink.exe' : 'jlink')
mustExist(jlink, 'jlink（需要完整 JDK，而非仅 JRE）')

const python = process.env.PYTHON || (isWin ? 'python' : 'python3')

console.log('[1/5] 重建输出目录 ' + outDir)
fs.rmSync(outDir, { recursive: true, force: true })
fs.mkdirSync(outDir, { recursive: true })

console.log('[2/5] jlink 生成定制 JRE')
const modules = [
  'java.se',
  'jdk.unsupported',
  'jdk.unsupported.desktop',
  'jdk.crypto.ec',
  'jdk.crypto.cryptoki',
  'jdk.crypto.mscapi',
  'jdk.charsets',
  'jdk.localedata',
  'jdk.zipfs',
  'jdk.jfr',
  'jdk.management',
  'jdk.net',
  'jdk.httpserver',
  'jdk.naming.dns',
  'jdk.xml.dom',
].filter((m) => {
  const jmod = path.join(jdkDir, 'jmods', m + '.jmod')
  if (!fs.existsSync(jmod)) {
    console.warn('  跳过不存在的模块：' + m)
    return false
  }
  return true
}).join(',')
run(jlink, [
  '--add-modules', modules,
  '--strip-debug',
  '--no-header-files',
  '--no-man-pages',
  '--compress=2',
  '--output', path.join(outDir, 'jre'),
], 'jlink')

console.log('[3/5] 解压 PostgreSQL 16 便携运行时与 pgvector 扩展')
const pgsqlOut = path.join(outDir, 'pgsql')
const pgPython = [
  'import sys, os, io, zipfile, tarfile, shutil',
  'pg_jar, vec_zip, pgsql_out = sys.argv[1], sys.argv[2], sys.argv[3]',
  'z = zipfile.ZipFile(pg_jar)',
  'txz = [n for n in z.namelist() if n.endswith(".txz")][0]',
  'data = z.read(txz)',
  't = tarfile.open(fileobj=io.BytesIO(data), mode="r:xz")',
  'os.makedirs(pgsql_out, exist_ok=True)',
  'try:',
  '    t.extractall(pgsql_out, filter="data")',
  'except TypeError:',
  '    t.extractall(pgsql_out)',
  'for name in list(zipfile.ZipFile(pg_jar).namelist()):',
  '    pass',
  'vz = zipfile.ZipFile(vec_zip)',
  'for n in vz.namelist():',
  '    if n.endswith("/"): continue',
  '    if n.startswith("lib/") and n.endswith(".dll"):',
  '        dest = os.path.join(pgsql_out, "lib", os.path.basename(n))',
  '    elif n.startswith("share/extension/"):',
  '        dest = os.path.join(pgsql_out, "share", "extension", os.path.basename(n))',
  '    else:',
  '        continue',
  '    os.makedirs(os.path.dirname(dest), exist_ok=True)',
  '    with open(dest, "wb") as f: f.write(vz.read(n))',
  'print("pg+vector extracted")',
].join('\n')
run(python, ['-c', pgPython, pgJarPath, vectorZipPath, pgsqlOut], '解压 PostgreSQL/pgvector')

// 删除运行时不用的链接库与文档，压缩包体
function removeGlob(dir, suffix) {
  if (!fs.existsSync(dir)) return
  for (const f of fs.readdirSync(dir)) {
    if (f.toLowerCase().endsWith(suffix)) {
      try { fs.rmSync(path.join(dir, f), { force: true }) } catch { /* 忽略 */ }
    }
  }
}
removeGlob(path.join(pgsqlOut, 'lib'), '.lib')
for (const sub of ['doc', 'man', 'locale']) {
  fs.rmSync(path.join(pgsqlOut, 'share', sub), { recursive: true, force: true })
}

console.log('[4/5] 复制后端 jar 与本地模型')
fs.copyFileSync(jarPath, path.join(outDir, 'learnassist.jar'))
const modelsOut = path.join(outDir, 'models')
fs.mkdirSync(modelsOut, { recursive: true })
fs.cpSync(modelsDir, modelsOut, { recursive: true })

console.log('[5/5] 校验关键文件')
const required = [
  path.join(outDir, 'jre', 'bin', isWin ? 'java.exe' : 'java'),
  path.join(pgsqlOut, 'bin', isWin ? 'initdb.exe' : 'initdb'),
  path.join(pgsqlOut, 'bin', isWin ? 'pg_ctl.exe' : 'pg_ctl'),
  path.join(pgsqlOut, 'bin', isWin ? 'postgres.exe' : 'postgres'),
  path.join(pgsqlOut, 'lib', isWin ? 'pg_trgm.dll' : 'pg_trgm.so'),
  path.join(pgsqlOut, 'lib', isWin ? 'vector.dll' : 'vector.so'),
  path.join(pgsqlOut, 'share', 'extension', 'vector.control'),
  path.join(pgsqlOut, 'share', 'extension', 'pg_trgm.control'),
  path.join(outDir, 'learnassist.jar'),
  path.join(modelsOut, 'Xenova', 'all-MiniLM-L6-v2', 'onnx', 'model_quantized.onnx'),
]
const missing = required.filter((p) => !fs.existsSync(p))
if (missing.length) fail('运行时仍缺少：' + missing.join('、'))

const manifest = {
  builtAt: new Date().toISOString(),
  jdk: jdkDir,
  sources: {
    postgres: 'PostgreSQL 16.16（zonky embedded-postgres-binaries-windows-amd64 16.16.0）',
    pgvector: 'pgvector 1.0.0 for PostgreSQL 16（andreiramani/pgvector_pgsql_windows）',
    jar: path.basename(jarPath),
    models: 'Xenova all-MiniLM-L6-v2 + whisper-tiny',
  },
  sha256: {
    jar: sha256(jarPath),
    vectorZip: sha256(vectorZipPath),
  },
  sizes: {
    totalBytes: dirSize(outDir),
    jreBytes: dirSize(path.join(outDir, 'jre')),
    pgsqlBytes: dirSize(pgsqlOut),
    modelsBytes: dirSize(modelsOut),
    jarBytes: fs.statSync(path.join(outDir, 'learnassist.jar')).size,
  },
}
fs.writeFileSync(path.join(outDir, 'manifest.json'), JSON.stringify(manifest, null, 2) + '\n')
console.log('完成。运行时输出：' + outDir)
console.log('  JRE：' + (manifest.sizes.jreBytes / 1048576).toFixed(1) + ' MB')
console.log('  PostgreSQL：' + (manifest.sizes.pgsqlBytes / 1048576).toFixed(1) + ' MB')
console.log('  模型：' + (manifest.sizes.modelsBytes / 1048576).toFixed(1) + ' MB')
console.log('  jar：' + (manifest.sizes.jarBytes / 1048576).toFixed(1) + ' MB')
console.log('  合计：' + (manifest.sizes.totalBytes / 1048576).toFixed(1) + ' MB')
