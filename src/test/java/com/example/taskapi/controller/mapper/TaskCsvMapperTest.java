package com.example.taskapi.controller.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.taskapi.domain.Task;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class TaskCsvMapperTest {

  private static final String HEADER = "id,title,description,completed,createdAt\n";

  private final TaskCsvMapper taskCsvMapper = new TaskCsvMapper();

  private static Task task(long id, String title, String description, boolean completed) {
    Task task = new Task(title, description);
    task.setCompleted(completed);
    ReflectionTestUtils.setField(task, "id", id);
    ReflectionTestUtils.setField(task, "createdAt", Instant.parse("2026-01-01T10:00:00Z"));
    return task;
  }

  @Test
  void tasksToCsvWithEmptyListReturnsHeaderOnly() {
    assertThat(taskCsvMapper.tasksToCsv(List.of())).isEqualTo(HEADER);
  }

  @Test
  void tasksToCsvWritesOneLinePerTaskInGivenOrder() {
    String csv =
        taskCsvMapper.tasksToCsv(List.of(task(1, "A", "desc", true), task(2, "B", "x", false)));

    assertThat(csv)
        .isEqualTo(
            HEADER + "1,A,desc,true,2026-01-01T10:00:00Z\n" + "2,B,x,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvWritesNullDescriptionAsEmptyField() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "A", null, false)));

    assertThat(csv).isEqualTo(HEADER + "1,A,,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvQuotesFieldContainingComma() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "a,b", null, false)));

    assertThat(csv).isEqualTo(HEADER + "1,\"a,b\",,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvQuotesFieldAndDoublesQuotes() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "say \"hi\"", null, false)));

    assertThat(csv).isEqualTo(HEADER + "1,\"say \"\"hi\"\"\",,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvQuotesFieldContainingLineBreaks() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "T", "l1\nl2\r\nl3", false)));

    assertThat(csv).isEqualTo(HEADER + "1,T,\"l1\nl2\r\nl3\",false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvQuotesFieldContainingCarriageReturnOnly() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "T", "a\rb", false)));

    assertThat(csv).isEqualTo(HEADER + "1,T,\"a\rb\",false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvLeavesPlainFieldUnquoted() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "Plain title; ok", "é", false)));

    assertThat(csv).isEqualTo(HEADER + "1,Plain title; ok,é,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvPrefixesTitleStartingWithEquals() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "=SUM(A1)", null, false)));

    assertThat(csv).isEqualTo(HEADER + "1,'=SUM(A1),,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvPrefixesTitleStartingWithPlus() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "+1", null, false)));

    assertThat(csv).isEqualTo(HEADER + "1,'+1,,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvPrefixesTitleStartingWithMinus() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "-1", null, false)));

    assertThat(csv).isEqualTo(HEADER + "1,'-1,,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvPrefixesTitleStartingWithAt() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "@cmd", null, false)));

    assertThat(csv).isEqualTo(HEADER + "1,'@cmd,,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvPrefixesTitleStartingWithTab() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "\tx", null, false)));

    assertThat(csv).isEqualTo(HEADER + "1,'\tx,,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvPrefixesThenQuotesTitleStartingWithCarriageReturn() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "\rx", null, false)));

    assertThat(csv).isEqualTo(HEADER + "1,\"'\rx\",,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvPrefixesDescriptionStartingWithFormulaCharacter() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "T", "=1+1", false)));

    assertThat(csv).isEqualTo(HEADER + "1,T,'=1+1,false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvPrefixesThenQuotesFormulaContainingCommaOrQuote() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "=1,2", "-\"x\"", false)));

    assertThat(csv).isEqualTo(HEADER + "1,\"'=1,2\",\"'-\"\"x\"\"\",false,2026-01-01T10:00:00Z\n");
  }

  @Test
  void tasksToCsvDoesNotPrefixFormulaCharacterNotInFirstPosition() {
    String csv = taskCsvMapper.tasksToCsv(List.of(task(1, "a=b", "x-1 @y +z", false)));

    assertThat(csv).isEqualTo(HEADER + "1,a=b,x-1 @y +z,false,2026-01-01T10:00:00Z\n");
  }
}
