package com.example.taskapi.controller.mapper;

import com.example.taskapi.domain.Task;
import java.util.List;
import org.springframework.stereotype.Component;

/** Writes tasks as CSV (RFC 4180 quoting, {@code \n} line terminator). */
@Component
public class TaskCsvMapper {

  private static final String HEADER = "id,title,description,completed,createdAt";
  private static final String LINE_TERMINATOR = "\n";
  private static final String FORMULA_PREFIXES = "=+-@\t\r";

  public String tasksToCsv(List<Task> tasks) {
    StringBuilder csv = new StringBuilder(HEADER).append(LINE_TERMINATOR);
    for (Task task : tasks) {
      csv.append(task.getId())
          .append(',')
          .append(escape(task.getTitle()))
          .append(',')
          .append(escape(task.getDescription()))
          .append(',')
          .append(task.isCompleted())
          .append(',')
          .append(task.getCreatedAt())
          .append(LINE_TERMINATOR);
    }
    return csv.toString();
  }

  /**
   * Prefixes a value starting with a spreadsheet formula character (=, +, -, @, TAB, CR) with an
   * apostrophe, then quotes it if it contains a comma, quote, CR or LF and doubles its quotes; null
   * -> empty.
   */
  private static String escape(String value) {
    if (value == null) {
      return "";
    }
    if (startsWithFormulaCharacter(value)) {
      value = "'" + value;
    }
    if (value.contains(",")
        || value.contains("\"")
        || value.contains("\r")
        || value.contains("\n")) {
      return "\"" + value.replace("\"", "\"\"") + "\"";
    }
    return value;
  }

  private static boolean startsWithFormulaCharacter(String value) {
    return !value.isEmpty() && FORMULA_PREFIXES.indexOf(value.charAt(0)) >= 0;
  }
}
