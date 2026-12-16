#!/usr/bin/env python3
"""生成演示种子用的资料文件（PDF / DOCX / Markdown）。

输出到 backend/src/main/resources/demo/，由后端 DemoSeeder 写入演示账号的文档库。
重新生成：python scripts/make-demo-assets.py
"""
from pathlib import Path

import fitz
from docx import Document

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "backend" / "src" / "main" / "resources" / "demo"
FONT_CANDIDATES = [
    r"C:\Windows\Fonts\simhei.ttf",
    r"C:\Windows\Fonts\msyh.ttc",
    "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc",
]

PDF_PAGES = [
    [
        ("title", "操作系统 · 进程与线程（课堂笔记）"),
        ("sub", "第 3 章 进程管理"),
        ("h", "1.1 进程的定义"),
        ("p", "进程是程序在一个数据集合上的一次运行过程，是系统进行资源分配和独立调度的基本单位。每个进程都拥有独立的地址空间、打开的文件表以及至少一个执行线程。进程的创建与撤销都要由操作系统在内核中完成。"),
        ("h", "1.2 线程的定义"),
        ("p", "线程是进程内部的一条执行路径，是 CPU 调度的基本单位。同一进程内的多个线程共享该进程的地址空间、全局变量和打开的文件，但每个线程拥有自己独立的栈、寄存器上下文和程序计数器。"),
        ("h", "1.3 引入线程的目的"),
        ("p", "引入线程主要是为了减小程序并发执行时的时空开销。进程是资源分配的载体，线程是调度的载体。把调度与资源分配分开之后，同一进程内的线程切换不必更换地址空间，切换代价显著降低。"),
    ],
    [
        ("title", "第 3 章 进程管理（续）"),
        ("h", "2.1 上下文切换做了什么"),
        ("p", "上下文切换是指内核暂停当前正在执行的执行流、保存其执行现场，然后恢复另一个执行流的现场并让它继续运行的过程。需要保存与恢复的内容包括程序计数器、通用寄存器、栈指针、状态字，以及与该执行流绑定的内存映射信息。"),
        ("h", "2.2 进程切换为什么更贵"),
        ("p", "进程切换必须更换页表基址寄存器所指向的地址空间。地址空间一旦更换，处理器中缓存的地址翻译结果（TLB）随之失效，内核需要刷新或标记这些表项；随后新进程访问代码与数据时会连续触发缺页与缓存未命中，这部分隐式开销往往比保存寄存器本身大得多。因此进程切换的直接开销与间接开销都高于线程切换。"),
        ("h", "2.3 线程切换的代价"),
        ("p", "线程切换发生在同一进程内部，地址空间与页表保持不变，TLB 无需刷新，内核只需要保存与恢复线程私有的寄存器集合、栈指针和程序计数器。这也是多线程模型在高并发服务器中被广泛采用的重要原因。"),
    ],
    [
        ("title", "第 3 章 进程管理（续）"),
        ("h", "3.1 时间片轮转调度"),
        ("p", "时间片轮转（Round Robin，RR）是一种抢占式调度算法：就绪队列中的进程按到达顺序轮流获得一个固定长度的时间片，时间片用完而进程尚未结束时，该进程被剥夺处理机并重新排到就绪队列尾部。"),
        ("h", "3.2 时间片长度的影响"),
        ("p", "时间片长度的选择直接决定算法性能。若时间片过大，使每个进程都能在一个时间片内完成，则 RR 退化为先来先服务（FCFS）；若时间片过小，进程切换过于频繁，上下文切换开销在总时间中的占比上升，系统吞吐量下降。一般取 10 到 100 毫秒。"),
        ("h", "3.3 多级反馈队列"),
        ("p", "多级反馈队列设置多个优先级不同的就绪队列，新进程进入最高优先级队列，时间片较短；若一个时间片内没有完成，则降到下一级队列并放宽时间片。这样既照顾了短作业，又保证了长作业最终能够完成。"),
    ],
    [
        ("title", "第 3 章 进程管理（续）"),
        ("h", "4.1 临界区与互斥"),
        ("p", "临界区是一次只允许一个进程进入的代码段，访问共享资源的操作必须放在临界区内完成。互斥是指同一时刻至多只有一个进程处于临界区。为实现互斥，需要遵守空闲让进、忙则等待、有限等待与让权等待四条准则。"),
        ("h", "4.2 信号量"),
        ("p", "信号量是由整型变量与等待队列组成的同步机制，只允许通过申请（P 操作）与释放（V 操作）访问。P 操作将信号量减一，若结果小于零则调用进程阻塞；V 操作将信号量加一，若结果不大于零则唤醒一个等待进程。"),
        ("h", "4.3 死锁的四个必要条件"),
        ("p", "死锁是指一组进程互相等待对方持有的资源而永远无法推进。产生死锁必须同时满足四个条件：互斥条件、请求与保持条件、不可抢占条件、循环等待条件。破坏其中任意一个即可避免死锁，例如按序申请资源破坏循环等待。"),
    ],
]


def pick_font() -> str:
    for f in FONT_CANDIDATES:
        if Path(f).exists():
            return f
    raise SystemExit("找不到可用的中文字体")


def wrap(font, text, size, max_width):
    lines = []
    for raw in text.split("\n"):
        cur = ""
        for ch in raw:
            if font.text_length(cur + ch, fontsize=size) > max_width and cur:
                lines.append(cur)
                cur = ch
            else:
                cur += ch
        lines.append(cur)
    return lines


def make_pdf(path: Path, font_path: str):
    doc = fitz.open()
    font = fitz.Font(fontfile=font_path)
    for blocks in PDF_PAGES:
        page = doc.new_page(width=595, height=842)
        page.insert_font(fontname="hei", fontfile=font_path)
        y = 64
        for kind, text in blocks:
            if kind == "title":
                size, gap, color = 19, 14, (0.08, 0.08, 0.10)
            elif kind == "sub":
                size, gap, color = 11, 24, (0.35, 0.35, 0.40)
            elif kind == "h":
                size, gap, color = 13.5, 8, (0.06, 0.06, 0.09)
            else:
                size, gap, color = 11, 10, (0.12, 0.12, 0.14)
            for line in wrap(font, text, size, 595 - 64 * 2):
                if y > 842 - 56:
                    break
                page.insert_text((64, y), line, fontname="hei", fontsize=size, color=color)
                y += size + (gap if kind in ("p", "h") else 6)
            y += 6
    doc.subset_fonts()
    doc.save(path, garbage=4, deflate=True)
    doc.close()


def make_docx(path: Path):
    doc = Document()
    doc.add_heading("计算机网络 · TCP 与拥塞控制（复习提纲）", level=1)
    sections = [
        ("1 TCP 三次握手", [
            "第一步：客户端发送 SYN=1、序号 seq=x 的报文段，进入 SYN_SENT 状态。",
            "第二步：服务端收到后回复 SYN=1、ACK=1、确认号 ack=x+1，同时携带自己的初始序号 seq=y，进入 SYN_RCVD 状态。",
            "第三步：客户端再回复 ACK=1、确认号 ack=y+1，连接建立。",
            "为什么需要三次而不是两次：TCP 是面向连接的可靠传输协议，双方都必须确认自己的发送能力与对方的接收能力，并同步各自的初始序号。若只有两次握手，服务端在回复确认后就建立连接，而客户端可能并没有收到这个确认；网络中滞留的历史重复连接请求到达服务端时，服务端会错误地建立连接并长期等待，浪费资源。第三次确认让服务端确认客户端已经收到了自己的初始序号。",
        ]),
        ("2 TCP 四次挥手", [
            "客户端发送 FIN 报文段请求关闭连接；服务端回复 ACK，进入半关闭状态，仍可继续发送尚未传完的数据；服务端数据发送完后发送 FIN；客户端回复 ACK 并进入 TIME_WAIT 状态，等待 2MSL 后彻底关闭连接。",
        ]),
        ("3 滑动窗口与流量控制", [
            "流量控制解决的是发送方与接收方速度不匹配的问题。接收方在确认报文中携带接收窗口 rwnd 字段，发送方据此限制未确认数据的数量，窗口大小随确认推进而滑动。当接收窗口为 0 时，发送方启动持续计时器，定时发送零窗口探测报文。",
        ]),
        ("4 拥塞控制", [
            "慢开始：拥塞窗口 cwnd 从 1 个报文段开始，每经过一个往返时间按指数增长，直到达到慢开始门限 ssthresh。",
            "拥塞避免：cwnd 超过 ssthresh 后改为每经过一个往返时间加 1，按线性增长。",
            "快重传：收到三个重复确认时立即重传丢失的报文段，不必等待超时。",
            "快恢复：快重传后把 ssthresh 减半，将 cwnd 设为新的 ssthresh 并进入拥塞避免阶段。",
        ]),
    ]
    for title, paras in sections:
        doc.add_heading(title, level=2)
        for p in paras:
            doc.add_paragraph(p)
    doc.save(path)


MD_CONTENT = """# 高等数学 · 极限与连续（速记）

## 1 极限的定义

设函数 f(x) 在点 a 的某个去心邻域内有定义。若对任意给定的 ε > 0，都存在 δ > 0，使得当 0 < |x - a| < δ 时总有 |f(x) - L| < ε，则称 L 是 f(x) 当 x 趋于 a 时的极限，记作 lim f(x) = L。

数列极限是同样的思想：对任意 ε > 0，存在正整数 N，当 n > N 时 |a_n - L| < ε。ε 刻画精度，N 或 δ 刻画从哪一步开始成立。

## 2 两个重要极限

第一个重要极限：lim(x→0) sin x / x = 1。它把三角函数的极限转化为代数形式，是推导三角函数导数的基础。

第二个重要极限：lim(x→∞) (1 + 1/x)^x = e，以及等价形式 lim(x→0) (1 + x)^(1/x) = e。它定义了自然常数 e，也是处理幂指函数极限的基本工具。

## 3 等价无穷小替换

当 x→0 时，sin x ~ x，tan x ~ x，arcsin x ~ x，1 - cos x ~ x²/2，ln(1 + x) ~ x，e^x - 1 ~ x。

等价无穷小只能在整体乘除的因子中替换，不能在加减项中随意替换，否则会产生错误。

## 4 连续与间断点

函数 f(x) 在点 a 处连续，当且仅当 f(x) 在 a 处的极限存在、函数值存在，且极限值等于函数值。

间断点按左右极限分为三类：可去间断点（左右极限存在且相等但不等于函数值）、跳跃间断点（左右极限存在但不相等）、第二类间断点（左右极限至少有一个不存在，如无穷间断点与振荡间断点）。
"""


LECTURE_SENTENCES = [
    "同学们好，这一节课我们来讲进程与线程。",
    "进程是资源分配的基本单位，线程是 CPU 调度的基本单位。",
    "同一进程中的线程共享地址空间，因此线程切换不需要更换页表，也不会刷新 TLB。",
    "而进程切换必须更换地址空间，页表一换，TLB 随之失效，这就是进程切换开销更大的原因。",
]


def make_lecture_transcript(out_dir: Path):
    """演示录音 demo-lecture.wav 由 Windows SAPI 的中文语音（Huihui）合成，见 README 演示种子说明。
    这里按录音真实时长和讲稿字数比例生成带毫秒时间戳的分段（等价于本地 Whisper 的输出格式）。"""
    wav = out_dir / "demo-lecture.wav"
    if not wav.exists():
        print("跳过 demo-lecture.transcript.json：缺 demo-lecture.wav")
        return
    import json
    import wave

    w = wave.open(str(wav), "rb")
    duration_ms = round(w.getnframes() / w.getframerate() * 1000)
    w.close()

    def weight(s: str) -> int:
        return len([c for c in s if c not in "，。！？、；： \"'"])

    total = sum(weight(s) for s in LECTURE_SENTENCES)
    segments, acc = [], 0
    for i, s in enumerate(LECTURE_SENTENCES):
        start = round(duration_ms * acc / total)
        acc += weight(s)
        end = duration_ms if i == len(LECTURE_SENTENCES) - 1 else round(duration_ms * acc / total)
        segments.append({"startMs": start, "endMs": end, "text": s})
    (out_dir / "demo-lecture.transcript.json").write_text(
        json.dumps({"durationMs": duration_ms, "segments": segments}, ensure_ascii=False, indent=2),
        encoding="utf-8",
    )


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    font = pick_font()
    make_pdf(OUT / "demo-os.pdf", font)
    make_docx(OUT / "demo-tcp.docx")
    (OUT / "demo-math.md").write_text(MD_CONTENT, encoding="utf-8")
    make_lecture_transcript(OUT)
    for f in sorted(OUT.iterdir()):
        print(f"{f.name:16s} {f.stat().st_size:>8d} bytes")


if __name__ == "__main__":
    main()
