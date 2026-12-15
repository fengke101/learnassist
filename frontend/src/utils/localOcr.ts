import { createWorker, type Worker } from 'tesseract.js'

/**
 * 浏览器端图片文字识别：Tesseract.js 在它自己的 Worker 里跑，
 * 运行时（wasm）与中文语言包放同源 public/tesseract/。
 */
let cached: Promise<Worker> | null = null
let progressCb: ((percent: number) => void) | undefined

function getWorker(): Promise<Worker> {
  if (!cached) {
    cached = createWorker('chi_sim', 1, {
      workerPath: '/tesseract/worker.min.js',
      corePath: '/tesseract/core',
      langPath: '/tesseract/lang',
      workerBlobURL: false,
      logger: (m) => {
        if (m.status === 'recognizing text') {
          progressCb?.(Math.round(m.progress * 100))
        }
      },
    })
    cached.catch(() => {
      cached = null
    })
  }
  return cached
}

export async function ocrImage(
  file: File,
  onProgress?: (percent: number) => void,
): Promise<string> {
  progressCb = onProgress
  try {
    const worker = await getWorker()
    const { data } = await worker.recognize(file)
    return (data.text ?? '').trim()
  } finally {
    progressCb = undefined
  }
}
