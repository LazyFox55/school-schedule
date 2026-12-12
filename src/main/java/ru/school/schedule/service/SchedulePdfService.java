package ru.school.schedule.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.stereotype.Service;
import ru.school.schedule.dto.ScheduleDtos.LessonView;
import ru.school.schedule.dto.ScheduleDtos.ScheduleDay;
import ru.school.schedule.service.ScheduleReadService.ScheduleDocument;

/** Формирует текстовый PDF A4 из разрешённой выборки расписания. */
@Service
public class SchedulePdfService {
  /** Создаёт экземпляр для Spring или Flyway. */
  public SchedulePdfService() {}

  private static final float MARGIN = 44;
  private static final float FOOTER_LIMIT = 68;
  private static final float BODY = 9;
  private static final float LEADING = 13;
  private static final float[] WIDTHS = {90, 148, 143, 126};
  private static final float TABLE_WIDTH = 507;
  private static final Color PURPLE = new Color(0x5E458D);
  private static final Color INK = new Color(0x30253F);
  private static final Color MUTED = new Color(0x665975);
  private static final Color TINT = new Color(0xEAE2F7);
  private static final Color RULE = new Color(0xE4DEEC);
  private static final Locale RUSSIAN = Locale.forLanguageTag("ru-RU");
  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu", RUSSIAN);
  private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", RUSSIAN);

  /**
   * Создаёт документ в памяти и отдаёт байты только после успешной записи.
   *
   * @param schedule согласованная выборка и название области
   * @return полностью сформированный PDF
   * @throws IOException если шрифт или документ не удалось обработать
   */
  public byte[] render(ScheduleDocument schedule) throws IOException {
    try (PDDocument document = new PDDocument();
        InputStream regularFile = getClass().getResourceAsStream("/fonts/NotoSans-Regular.ttf");
        InputStream boldFile = getClass().getResourceAsStream("/fonts/NotoSans-Bold.ttf");
        ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      if (regularFile == null || boldFile == null) {
        throw new IOException("Не найден встроенный шрифт");
      }
      document.getDocumentInformation().setTitle("Школьное расписание");
      PDType0Font regular = PDType0Font.load(document, regularFile);
      PDType0Font bold = PDType0Font.load(document, boldFile);
      try (Layout layout = new Layout(document, regular, bold, schedule)) {
        layout.newPage();
        for (ScheduleDay day : schedule.view().days()) {
          layout.day(day);
        }
      }
      document.save(output);
      return output.toByteArray();
    }
  }

  private static String date(LocalDate date) {
    return DATE.format(date);
  }

  private static String dayLabel(LocalDate date) {
    String name = date.getDayOfWeek().getDisplayName(TextStyle.FULL, RUSSIAN);
    return name.substring(0, 1).toUpperCase(RUSSIAN) + name.substring(1) + ", " + date(date);
  }

  private static List<String> wrap(String value, PDType0Font font, float size, float width)
      throws IOException {
    StringBuilder visible = new StringBuilder();
    for (int offset = 0; offset < value.length();) {
      int codePoint = value.codePointAt(offset);
      offset += Character.charCount(codePoint);
      if (Character.isWhitespace(codePoint) || Character.isISOControl(codePoint)) {
        visible.append(' ');
        continue;
      }
      String glyph = Character.toString(codePoint);
      try {
        font.encode(glyph);
        visible.append(glyph);
      } catch (IllegalArgumentException unsupported) {
        visible.append("U+").append(Integer.toHexString(codePoint).toUpperCase(Locale.ROOT));
      }
    }
    List<String> lines = new ArrayList<>();
    String line = "";
    for (String word : visible.toString().strip().split(" +")) {
      String combined = line.isEmpty() ? word : line + " " + word;
      if (measure(combined, font, size) <= width) {
        line = combined;
        continue;
      }
      if (!line.isEmpty()) lines.add(line);
      line = "";
      for (int offset = 0; offset < word.length();) {
        int cp = word.codePointAt(offset);
        offset += Character.charCount(cp);
        String glyph = Character.toString(cp);
        if (!line.isEmpty() && measure(line + glyph, font, size) > width) {
          lines.add(line);
          line = "";
        }
        line += glyph;
      }
    }
    lines.add(line);
    return lines;
  }

  private static float measure(String text, PDType0Font font, float size) throws IOException {
    return font.getStringWidth(text) * size / 1000;
  }

  private static final class Layout implements AutoCloseable {
    private final PDDocument document;
    private final PDType0Font regular;
    private final PDType0Font bold;
    private final ScheduleDocument schedule;
    private PDPageContentStream stream;
    private float y;

    Layout(PDDocument document, PDType0Font regular, PDType0Font bold, ScheduleDocument schedule) {
      this.document = document;
      this.regular = regular;
      this.bold = bold;
      this.schedule = schedule;
    }

    void newPage() throws IOException {
      close();
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      stream = new PDPageContentStream(document, page);
      y = PDRectangle.A4.getHeight() - MARGIN;
      text("Школьное расписание", MARGIN, y - 18, bold, 21, PURPLE);
      y -= 36;
      for (String line : wrap(schedule.label(), bold, 11, TABLE_WIDTH)) {
        text(line, MARGIN, y, bold, 11, INK);
        y -= 15;
      }
      var view = schedule.view();
      String period = "week".equals(view.period())
          ? "Учебная неделя: " + date(view.weekStart()) + " - " + date(view.weekStart().plusDays(4))
          : "Дата: " + date(view.date());
      text(period, MARGIN, y, regular, 10, MUTED);
      y -= 15;
      if (view.notice() != null) {
        for (String line : wrap(view.notice().message(), regular, 10, TABLE_WIDTH)) {
          text(line, MARGIN, y, regular, 10, PURPLE);
          y -= 15;
        }
      }
      y -= 11;
      line(51);
      String footer = "Страница " + document.getNumberOfPages();
      text(footer, MARGIN + TABLE_WIDTH - measure(footer, regular, 9), 35, regular, 9, MUTED);
    }

    void day(ScheduleDay day) throws IOException {
      List<List<String>> first = day.lessons().isEmpty() ? List.of() : cells(day.lessons().getFirst());
      int openingHeight = first.isEmpty() ? 51 : 47 + rowHeight(first);
      if (y - openingHeight < FOOTER_LIMIT) newPage();
      heading(day, false);
      if (first.isEmpty()) {
        text(day.message(), MARGIN, y - 6, regular, 10, MUTED);
        y -= 27;
        return;
      }
      tableHeader();
      for (int index = 0; index < day.lessons().size(); index++) {
        List<List<String>> cells = index == 0 ? first : cells(day.lessons().get(index));
        int height = rowHeight(cells);
        if (y - height < FOOTER_LIMIT) {
          newPage();
          heading(day, true);
          tableHeader();
        }
        float x = MARGIN;
        for (int column = 0; column < WIDTHS.length; column++) {
          float lineY = y - 13;
          for (String value : cells.get(column)) {
            text(value, x + 7, lineY, column == 1 ? bold : regular, BODY, INK);
            lineY -= LEADING;
          }
          x += WIDTHS[column];
        }
        y -= height;
        line(y);
      }
      y -= 15;
    }

    private static int rowHeight(List<List<String>> cells) {
      return 10 + (int) LEADING * cells.stream().mapToInt(List::size).max().orElseThrow();
    }

    private List<List<String>> cells(LessonView lesson) throws IOException {
      String time = TIME.format(lesson.startsAt()) + " - " + TIME.format(lesson.endsAt());
      List<String> place = new ArrayList<>(
          wrap("Кабинет " + lesson.classroomCode(), regular, BODY, WIDTHS[3] - 14));
      place.addAll(wrap("Класс " + lesson.classCode(), regular, BODY, WIDTHS[3] - 14));
      if (lesson.subgroupNumber() != null) place.add("Подгруппа " + lesson.subgroupNumber());
      return List.of(List.of(lesson.lessonNumber() + " урок", time),
          wrap(lesson.subjectName(), bold, BODY, WIDTHS[1] - 14),
          wrap(lesson.teacherName(), regular, BODY, WIDTHS[2] - 14), place);
    }

    private void heading(ScheduleDay day, boolean continuation) throws IOException {
      text(dayLabel(day.date()) + (continuation ? " (продолжение)" : ""),
          MARGIN, y - 11, bold, 13, PURPLE);
      y -= 24;
    }

    private void tableHeader() throws IOException {
      stream.setNonStrokingColor(TINT);
      stream.addRect(MARGIN, y - 23, TABLE_WIDTH, 23);
      stream.fill();
      List<String> labels = List.of("Урок и время", "Предмет", "Преподаватель", "Кабинет и класс");
      float x = MARGIN;
      for (int index = 0; index < WIDTHS.length; index++) {
        text(labels.get(index), x + 7, y - 15, bold, 9, PURPLE);
        x += WIDTHS[index];
      }
      y -= 23;
    }

    private void line(float at) throws IOException {
      stream.setStrokingColor(RULE);
      stream.setLineWidth(0.5f);
      stream.moveTo(MARGIN, at);
      stream.lineTo(MARGIN + TABLE_WIDTH, at);
      stream.stroke();
    }

    private void text(String content, float x, float at, PDType0Font font, float size, Color ink)
        throws IOException {
      stream.beginText();
      stream.setNonStrokingColor(ink);
      stream.setFont(font, size);
      stream.newLineAtOffset(x, at);
      stream.showText(content);
      stream.endText();
    }

    @Override
    public void close() throws IOException {
      if (stream != null) {
        PDPageContentStream opened = stream;
        stream = null;
        opened.close();
      }
    }
  }
}
