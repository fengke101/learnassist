import { createWorker, type Worker } from 'tesseract.js'
import { requireAssets, OCR_ASSETS } from './localModelAssets'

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
  await requireAssets(OCR_ASSETS, '图片文字识别')
  progressCb = onProgress
  try {
    const worker = await getWorker()
    const { data } = await worker.recognize(file)
    return tidyChinese((data.text ?? '').trim())
  } finally {
    progressCb = undefined
  }
}

/** Tesseract 会在汉字之间插空格：「时 间 片 轮转」→「时间片轮转」 */
function tidyChinese(text: string): string {
  return text.replace(/(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])/g, '')
}
