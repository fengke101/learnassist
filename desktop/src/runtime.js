'use strict'

const { spawn } = require('node:child_process')
const { EventEmitter } = require('node:events')
const crypto = require('node:crypto')
const fs = require('node:fs')
const http = require('node:http')
const net = require('node:net')
const path = require('node:path')

const HTTP_PORT_BASE = 19090
const HTTP_PORT_TRIES = 20
const HTTP_HEALTH_TIMEOUT_MS = 120000

class RuntimeError extends Error {}

function findFreePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer()
    srv.unref()
    srv.on('error', reject)
    srv.listen(0, '127.0.0.1', () => {
      const port = srv.address().port
      srv.close(() => resolve(port))
    })
  })
}

function isPortFree(port) {
  return new Promise((resolve) => {
    const srv = net.createServer()
    srv.unref()
    srv.on('error', () => resolve(false))
    srv.listen(port, '127.0.0.1', () => {
      srv.close(() => resolve(true))
    })
  })
}

function waitForPort(host, port, timeoutMs) {
  const deadline = Date.now() + timeoutMs
  return new Promise((resolve, reject) => {
    const attempt = () => {
      const sock = net.createConnection({ host, port })
      let done = false
      sock.once('connect', () => { done = true; sock.destroy(); resolve(true) })
      sock.once('error', () => {
        sock.destroy()
        if (done) return
        if (Date.now() > deadline) return reject(new RuntimeError('等待端口就绪超时：' + host + ':' + port))
        setTimeout(attempt, 300)
      })
    }
    attempt()
  })
}

function readTail(file, maxBytes = 4000) {
  try {
    const st = fs.statSync(file)
    const size = Math.min(st.size, maxBytes)
    const fd = fs.openSync(file, 'r')
    const buf = Buffer.alloc(size)
    fs.readSync(fd, buf, 0, size, st.size - size)
    fs.closeSync(fd)
    return buf.toString('utf8')
  } catch {
    return ''
  }
}

function walkFiles(dir) {
  const out = []
  if (!fs.existsSync(dir)) return out
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) out.push(...walkFiles(full))
    else if (entry.isFile()) out.push(full)
  }
  return out
}

class RuntimeManager extends EventEmitter {
  constructor(options) {
    super()
    this.runtimeRoot = options.runtimeRoot
    this.dataRoot = options.dataRoot
    this.logger = options.logger
    this.isWindows = process.platform === 'win32'
    this.pgBinDir = path.join(this.runtimeRoot, 'pgsql', 'bin')
    this.pgRoot = path.join(this.runtimeRoot, 'pgsql')
    this.pgDataDir = path.join(this.dataRoot, 'pgdata')
    this.pgLogFile = path.join(this.dataRoot, 'logs', 'postgres.log')
    this.backendLogFile = path.join(this.dataRoot, 'logs', 'backend.log')
    this.backendErrLogFile = path.join(this.dataRoot, 'logs', 'backend.err.log')
    this.configDir = path.join(this.dataRoot, 'config')
    this.dbConfigFile = path.join(this.configDir, 'db.json')
    this.uploadsDir = path.join(this.dataRoot, 'data', 'uploads')
    this.modelsDir = path.join(this.dataRoot, 'data', 'models')
    this.logsDir = path.join(this.dataRoot, 'logs')
    this.tmpDir = path.join(this.dataRoot, 'tmp')
    this.jarPath = path.join(this.runtimeRoot, 'learnassist.jar')
    this.javaBin = path.join(this.runtimeRoot, 'jre', 'bin', this.isWindows ? 'java.exe' : 'java')
    this.child = null
    this.pgPort = null
    this.httpPort = null
    this.url = null
    this.stopping = false
    this.phase = 'init'
  }

  setPhase(phase, message) {
    this.phase = phase
    const payload = { phase, message, dataDir: this.dataRoot, logsDir: this.logsDir }
    this.logger.info('[phase] ' + phase + ': ' + message)
    this.emit('status', payload)
  }

  bin(name) {
    return path.join(this.pgBinDir, name + (this.isWindows ? '.exe' : ''))
  }

  validateRuntime() {
    const need = [
      this.javaBin,
      this.bin('initdb'),
      this.bin('pg_ctl'),
      this.bin('postgres'),
      this.jarPath,
    ]
    const missing = need.filter((p) => !fs.existsSync(p))
    if (missing.length > 0) {
      throw new RuntimeError('桌面运行时文件不完整，缺少：' + missing.join('、'))
    }
  }

  ensureDirs() {
    for (const dir of [this.dataRoot, this.pgDataDir, this.logsDir, this.configDir, this.uploadsDir, this.modelsDir, this.tmpDir, path.join(this.dataRoot, 'data')]) {
      fs.mkdirSync(dir, { recursive: true })
    }
  }

  copyModels() {
    const srcRoot = path.join(this.runtimeRoot, 'models')
    if (!fs.existsSync(srcRoot)) {
      this.logger.warn('运行时未附带模型目录，跳过模型预置：' + srcRoot)
      return 0
    }
    let copied = 0
    for (const src of walkFiles(srcRoot)) {
      const rel = path.relative(srcRoot, src)
      const dest = path.join(this.modelsDir, rel)
      let need = true
      try {
        const a = fs.statSync(src)
        const b = fs.statSync(dest)
        need = a.size !== b.size
      } catch {
        need = true
      }
      if (need) {
        fs.mkdirSync(path.dirname(dest), { recursive: true })
        fs.copyFileSync(src, dest)
        copied += 1
      }
    }
    if (copied > 0) this.logger.info('已预置本地模型文件 ' + copied + ' 个到 ' + this.modelsDir)
    return copied
  }

  readOrCreateDbConfig() {
    if (fs.existsSync(this.dbConfigFile)) {
      try {
        const parsed = JSON.parse(fs.readFileSync(this.dbConfigFile, 'utf8'))
        if (parsed && typeof parsed.password === 'string' && parsed.password.length >= 16) return parsed
      } catch {
        this.logger.warn('数据库配置文件损坏，将重新生成：' + this.dbConfigFile)
      }
    }
    const cfg = { username: 'postgres', password: crypto.randomBytes(24).toString('hex') }
    fs.writeFileSync(this.dbConfigFile, JSON.stringify(cfg, null, 2), { encoding: 'utf8', mode: 0o600 })
    return cfg
  }

  runCommand(command, args, options = {}) {
    const timeoutMs = options.timeoutMs || 60000
    const logStream = options.logStream || null
    return new Promise((resolve, reject) => {
      let stdout = ''
      let stderr = ''
      const child = spawn(command, args, {
        cwd: options.cwd || this.dataRoot,
        env: { ...process.env, TEMP: this.tmpDir, TMP: this.tmpDir, ...(options.env || {}) },
        windowsHide: true,
        stdio: ['ignore', 'pipe', 'pipe'],
      })
      const timer = setTimeout(() => {
        try { child.kill() } catch { /* 忽略 */ }
        reject(new RuntimeError('命令执行超时：' + path.basename(command) + ' ' + args.join(' ')))
      }, timeoutMs)
      child.stdout.on('data', (d) => {
        stdout += d.toString()
        if (logStream) logStream.write(d)
      })
      child.stderr.on('data', (d) => {
        stderr += d.toString()
        if (logStream) logStream.write(d)
      })
      child.on('error', (err) => {
        clearTimeout(timer)
        reject(new RuntimeError('无法执行 ' + command + '：' + err.message))
      })
      child.on('close', (code, signal) => {
        clearTimeout(timer)
        resolve({ code, signal, stdout, stderr })
      })
    })
  }

  async initdbIfNeeded() {
    const versionFile = path.join(this.pgDataDir, 'PG_VERSION')
    if (fs.existsSync(versionFile)) return
    const entries = fs.existsSync(this.pgDataDir) ? fs.readdirSync(this.pgDataDir) : []
    if (entries.length > 0) {
      throw new RuntimeError('数据库目录存在内容但缺少 PG_VERSION，可能上次初始化中途失败。请查看日志或手动处理：' + this.pgDataDir)
    }
    const cfg = this.readOrCreateDbConfig()
    const pwFile = path.join(this.configDir, '.initdb-pw')
    fs.writeFileSync(pwFile, cfg.password, { encoding: 'utf8', mode: 0o600 })
    const initLog = path.join(this.logsDir, 'initdb.log')
    const out = fs.createWriteStream(initLog, { flags: 'a' })
    this.setPhase('db-init', '首次启动，正在初始化本地数据库…')
    try {
      const res = await this.runCommand(this.bin('initdb'), [
        '-D', this.pgDataDir,
        '-U', cfg.username,
        '-E', 'UTF8',
        '--locale=C',
        '--auth=scram-sha-256',
        '--pwfile=' + pwFile,
      ], { timeoutMs: 120000, logStream: out })
      if (res.code !== 0) {
        throw new RuntimeError('初始化本地数据库失败（exit=' + res.code + '）：' + (res.stderr || res.stdout).trim().slice(-1200))
      }
      this.logger.info('数据库初始化完成：' + this.pgDataDir)
    } finally {
      try { fs.unlinkSync(pwFile) } catch { /* 忽略 */ }
      out.end()
    }
  }

  async stopStalePostgres() {
    const pidFile = path.join(this.pgDataDir, 'postmaster.pid')
    if (!fs.existsSync(pidFile)) return
    const status = await this.runCommand(this.bin('pg_ctl'), ['-D', this.pgDataDir, 'status'], { timeoutMs: 15000 })
    if (status.code === 0) {
      this.logger.warn('检测到本数据目录的旧 PostgreSQL 实例仍在运行，先停止它')
      await this.runCommand(this.bin('pg_ctl'), ['-D', this.pgDataDir, 'stop', '-m', 'fast'], { timeoutMs: 30000 })
      // 无论返回码如何，稍等后继续
    }
    if (fs.existsSync(pidFile)) {
      try { fs.unlinkSync(pidFile) } catch { /* 忽略 */ }
    }
  }

  runPostgresSingle(sql) {
    return new Promise((resolve, reject) => {
      const child = spawn(this.bin('postgres'), ['--single', '-D', this.pgDataDir, 'postgres'], {
        cwd: this.dataRoot,
        windowsHide: true,
        stdio: ['pipe', 'pipe', 'pipe'],
      })
      let stdout = ''
      let stderr = ''
      const timer = setTimeout(() => {
        try { child.kill() } catch { /* 忽略 */ }
        reject(new RuntimeError('单用户模式执行 SQL 超时'))
      }, 30000)
      child.stdout.on('data', (d) => { stdout += d.toString() })
      child.stderr.on('data', (d) => { stderr += d.toString() })
      child.on('error', (err) => {
        clearTimeout(timer)
        reject(new RuntimeError('无法以单用户模式运行 postgres：' + err.message))
      })
      child.on('close', (code) => {
        clearTimeout(timer)
        resolve({ code, stdout, stderr })
      })
      child.stdin.end(sql + '\n')
    })
  }

  async ensureAppDatabase() {
    const dbName = 'learnassist'
    const check = await this.runPostgresSingle("SELECT datname FROM pg_database WHERE datname = '" + dbName + "';")
    if (check.stdout.includes('datname = "' + dbName + '"')) return
    const res = await this.runPostgresSingle('CREATE DATABASE ' + dbName + ';')
    const output = (res.stdout || '') + (res.stderr || '')
    if (res.code !== 0 || /ERROR:/i.test(output)) {
      throw new RuntimeError('创建应用数据库 ' + dbName + ' 失败：' + output.trim().slice(-1200))
    }
    this.logger.info('已创建应用数据库 ' + dbName)
  }

  startPgCtl() {
    return new Promise((resolve, reject) => {
      // 注意：不能捕获 stdio 管道。Windows 下 postgres 后台进程会继承管道写端，
      // pg_ctl 已退出时 'close' 事件也不会触发，导致启动被误判为超时。
      const child = spawn(this.bin('pg_ctl'), [
        '-D', this.pgDataDir,
        '-l', this.pgLogFile,
        '-o', '-p ' + this.pgPort + ' -h 127.0.0.1',
        '-w',
        'start',
      ], { cwd: this.dataRoot, windowsHide: true, stdio: 'ignore' })
      const timer = setTimeout(() => {
        try { child.kill() } catch { /* 忽略 */ }
        reject(new RuntimeError('启动本地数据库超时，请查看日志：' + this.pgLogFile))
      }, 90000)
      child.on('error', (err) => {
        clearTimeout(timer)
        reject(new RuntimeError('无法执行 pg_ctl：' + err.message))
      })
      child.on('exit', (code) => {
        clearTimeout(timer)
        resolve(code)
      })
    })
  }

  async startPostgres() {
    await this.stopStalePostgres()
    this.setPhase('db-start', '正在启动本地数据库…')
    await this.ensureAppDatabase()
    this.pgPort = await findFreePort()
    const code = await this.startPgCtl()
    if (code !== 0) {
      const tail = readTail(this.pgLogFile)
      throw new RuntimeError('启动本地数据库失败（exit=' + code + '）：' + tail.trim().slice(-1400))
    }
    const readyExe = this.bin('pg_isready')
    if (fs.existsSync(readyExe)) {
      const ready = await this.runCommand(readyExe, ['-h', '127.0.0.1', '-p', String(this.pgPort), '-U', 'postgres'], { timeoutMs: 15000 })
      if (ready.code !== 0) {
        throw new RuntimeError('本地数据库未就绪：' + (ready.stderr || ready.stdout).trim())
      }
    } else {
      await waitForPort('127.0.0.1', this.pgPort, 20000)
    }
    this.logger.info('PostgreSQL 已就绪，127.0.0.1:' + this.pgPort)
  }

  async pickHttpPort() {
    for (let i = 0; i < HTTP_PORT_TRIES; i++) {
      const port = HTTP_PORT_BASE + i
      if (await isPortFree(port)) return port
    }
    return findFreePort()
  }

  waitForHealth(timeoutMs) {
    const deadline = Date.now() + timeoutMs
    const url = this.healthUrl()
    return new Promise((resolve, reject) => {
      const attempt = () => {
        if (this.child && this.child.exitCode !== null) {
          return reject(new RuntimeError('后端进程已提前退出（exit=' + this.child.exitCode + '）：' + readTail(this.backendErrLogFile).trim().slice(-1200) + readTail(this.backendLogFile).trim().slice(-1200)))
        }
        const req = http.get(url, { timeout: 2000 }, (res) => {
          res.resume()
          if (res.statusCode === 200) return resolve(true)
          retry()
        })
        req.on('timeout', () => { req.destroy(); retry() })
        req.on('error', () => { retry() })
      }
      const retry = () => {
        if (Date.now() > deadline) {
          return reject(new RuntimeError('等待后端健康检查超时：' + url + '。最近日志：\n' + (readTail(this.backendLogFile).trim().slice(-1400) || '(无)')))
        }
        setTimeout(attempt, 500)
      }
      attempt()
    })
  }

  healthUrl() {
    return 'http://127.0.0.1:' + this.httpPort + '/api/health'
  }

  async startBackend() {
    this.setPhase('backend-start', '正在启动应用后端（首次启动需建表，请稍候）…')
    this.httpPort = await this.pickHttpPort()
    const cfg = this.readOrCreateDbConfig()
    const outFd = fs.openSync(this.backendLogFile, 'a')
    const errFd = fs.openSync(this.backendErrLogFile, 'a')
    const env = {
      ...process.env,
      TEMP: this.tmpDir,
      TMP: this.tmpDir,
      SPRING_PROFILES_ACTIVE: 'prod,single',
      DB_HOST: '127.0.0.1',
      DB_PORT: String(this.pgPort),
      DB_NAME: 'learnassist',
      DB_USER: cfg.username,
      DB_PASSWORD: cfg.password,
      LEARNASSIST_STORAGE_ROOT: this.uploadsDir,
      LEARNASSIST_LOCAL_MODELS_DIR: this.modelsDir,
      LEARNASSIST_DEMO_SEED_ENABLED: 'false',
    }
    const child = spawn(this.javaBin, [
      '-Xms128m',
      '-Xmx768m',
      '-Dfile.encoding=UTF-8',
      '-Djava.awt.headless=true',
      '-Djava.io.tmpdir=' + this.tmpDir,
      '-jar', this.jarPath,
      '--server.port=' + this.httpPort,
    ], {
      cwd: this.dataRoot,
      env,
      windowsHide: true,
      stdio: ['ignore', outFd, errFd],
    })
    this.child = child
    child.on('exit', (code, signal) => {
      this.logger.warn('后端进程退出：code=' + code + ' signal=' + signal)
      if (!this.stopping) this.emit('backend-exit', { code, signal })
    })
    child.on('error', (err) => {
      this.logger.error('启动后端失败：' + err.message)
      if (!this.stopping) this.emit('backend-exit', { code: -1, signal: null, error: err.message })
    })
    fs.closeSync(outFd)
    fs.closeSync(errFd)
    await this.waitForHealth(HTTP_HEALTH_TIMEOUT_MS)
    this.url = 'http://127.0.0.1:' + this.httpPort + '/'
    this.logger.info('后端健康检查通过：' + this.healthUrl())
  }

  async start() {
    this.stopping = false
    this.setPhase('check', '检查运行环境…')
    this.validateRuntime()
    this.ensureDirs()
    this.copyModels()
    await this.initdbIfNeeded()
    await this.startPostgres()
    await this.startBackend()
    this.setPhase('ready', '启动完成')
    return { url: this.url, httpPort: this.httpPort, pgPort: this.pgPort }
  }

  async stop() {
    this.stopping = true
    const log = (...a) => this.logger.info(...a)
    const child = this.child
    this.child = null
    if (child && child.exitCode === null) {
      log('停止后端进程 pid=' + child.pid)
      try { child.kill() } catch { /* 忽略 */ }
      const exited = await new Promise((resolve) => {
        const t = setTimeout(() => resolve(false), 5000)
        child.once('exit', () => { clearTimeout(t); resolve(true) })
      })
      if (!exited && child.pid && this.isWindows) {
        await this.runCommand('taskkill', ['/PID', String(child.pid), '/T', '/F'], { timeoutMs: 15000 }).catch(() => {})
      }
    }
    if (fs.existsSync(path.join(this.pgDataDir, 'postmaster.pid'))) {
      log('停止 PostgreSQL')
      const res = await this.runCommand(this.bin('pg_ctl'), ['-D', this.pgDataDir, 'stop', '-m', 'fast'], { timeoutMs: 30000 }).catch((e) => ({ code: -1, stderr: e.message }))
      if (res.code !== 0) {
        this.logger.warn('pg_ctl stop 返回 ' + res.code + '：' + String(res.stderr || '').trim())
        try {
          const pid = parseInt(fs.readFileSync(path.join(this.pgDataDir, 'postmaster.pid'), 'utf8').split(/\r?\n/)[0], 10)
          if (pid > 0 && this.isWindows) {
            await this.runCommand('taskkill', ['/PID', String(pid), '/F'], { timeoutMs: 15000 }).catch(() => {})
          }
        } catch { /* 忽略 */ }
      }
    }
    this.logger.info('运行时已停止')
  }
}

module.exports = { RuntimeManager, RuntimeError, readTail }
