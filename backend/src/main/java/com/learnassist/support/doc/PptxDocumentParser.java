package com.learnassist.support.doc;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.sl.usermodel.GroupShape;
import org.apache.poi.sl.usermodel.Shape;
import org.apache.poi.sl.usermodel.Slide;
import org.apache.poi.sl.usermodel.SlideShow;
import org.apache.poi.sl.usermodel.TextShape;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.springframework.stereotype.Component;

import java.awt.geom.Rectangle2D;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * PowerPoint 解析。一张 slide 算一页，pageNo 就是 slide 序号。
 *
 * <p>幻灯片里的文本框是绝对定位的，XML 顺序不代表阅读顺序——不排序的话，
 * 标题、正文、页脚会交错。所以先按 (y, x) 排一遍，再拼成段落。
 *
 * <p>.pptx 走 XSLF；.ppt 是 PowerPoint 97-2003 的 OLE2 二进制格式，XSLF 只认 OOXML，
 * 根本打不开，这里交给 HSLF（poi-scratchpad 里已有）。HSLF 也打不开时把原因说清楚：
 * 上层会把这句写进 error_message，用户能看到是文件本身的问题，而不是笼统的「解析失败」。
 */
@Slf4j
@Component
public class PptxDocumentParser implements DocumentParser {

    @Override
    public List<String> supports() {
        return List.of("pptx", "ppt");
    }

    @Override
    public ParsedDocument parse(Path file) throws Exception {
        List<ParsedPage> pages = new ArrayList<>();
        int total = 0;

        try (InputStream in = Files.newInputStream(file);
             SlideShow<?, ?> show = open(file, in)) {

            int pageNo = 0;
            for (Slide<?, ?> slide : show.getSlides()) {
                pageNo++;

                List<TextBox> boxes = new ArrayList<>();
                collectText(slide.getShapes(), boxes);
                boxes.sort(Comparator.comparingDouble(TextBox::y).thenComparingDouble(TextBox::x));

                List<String> paragraphs = new ArrayList<>(boxes.size());
                for (TextBox box : boxes) {
                    paragraphs.add(box.text());
                    total += box.text().length();
                }
                pages.add(new ParsedPage(pageNo, slide.getTitle(), paragraphs));
            }
            log.info("PPT 解析完成：{} 页，{} 字符", pages.size(), total);
        }
        return new ParsedDocument(pages, total);
    }

    /** 按扩展名选格式；失败时抛带原因的异常 */
    private SlideShow<?, ?> open(Path file, InputStream in) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".ppt")) {
            try {
                return new HSLFSlideShow(in);
            } catch (Exception e) {
                throw new IllegalStateException(
                        ".ppt 是 PowerPoint 97-2003 二进制格式，XSLF 不支持；HSLF 也打不开这个文件（"
                                + e.getMessage() + "），请另存为 .pptx 后重新上传", e);
            }
        }
        try {
            return new XMLSlideShow(in);
        } catch (Exception e) {
            throw new IllegalStateException(
                    ".pptx 打开失败，文件可能已损坏或不是有效的 PowerPoint 文件（"
                            + e.getMessage() + "），请检查后重新上传", e);
        }
    }

    /** 递归收集文本框（组合里的文本框也算），坐标保持 POI 给出的原值 */
    private void collectText(List<? extends Shape<?, ?>> shapes, List<TextBox> out) {
        for (Shape<?, ?> shape : shapes) {
            if (shape instanceof TextShape<?, ?> text) {
                String value = text.getText();
                if (value == null || value.isBlank()) {
                    continue;
                }
                Rectangle2D anchor = shape.getAnchor();
                out.add(new TextBox(
                        anchor == null ? 0 : anchor.getY(),
                        anchor == null ? 0 : anchor.getX(),
                        value.trim()));
            } else if (shape instanceof GroupShape<?, ?> group) {
                collectText(group.getShapes(), out);
            }
        }
    }

    /** 一个文本框 = 一段；y 是行、x 是列 */
    private record TextBox(double y, double x, String text) {
    }
}
