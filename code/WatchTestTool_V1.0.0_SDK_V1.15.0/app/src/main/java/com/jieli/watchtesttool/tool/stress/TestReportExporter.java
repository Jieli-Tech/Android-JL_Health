package com.jieli.watchtesttool.tool.stress;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.jieli.watchtesttool.BuildConfig;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.util.WLog;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测报告导出：Excel（xlsx）测试结果 + 运行日志 + SDK 日志
 * @since 2026/10/21
 */
public class TestReportExporter {

    private static final String tag = "TestReportExporter";
    private static final String REPORT_FILE = "test_report.xlsx";
    private static final String RUN_LOG_FILE = "test_run_log.txt";
    private static final String LOG_DIR_NAME = "logs";

    private static final String XML_HEADER = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
    private static final int STYLE_DEFAULT = 0;
    private static final int STYLE_HEADER = 1;
    private static final int STYLE_WRAP = 2;
    private static final int STYLE_CENTER = 3;

    private static final SimpleDateFormat TIME_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
    private static final SimpleDateFormat FILE_TIME_FORMAT = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);
    private static final SimpleDateFormat LOG_FILE_TIME_FORMAT = new SimpleDateFormat("yyyyMMddHHmmss.SSS", Locale.US);
    private static final Pattern LOG_FILE_PATTERN = Pattern.compile("(\\d{14})\\.(\\d{3})\\.txt$",
            Pattern.CASE_INSENSITIVE);

    /**
     * 生成 ZIP 报告
     *
     * @return 导出结果
     */
    public ExportResult export(Context context, StressTestSession session) {
        if (null == session) {
            return ExportResult.failed("测试数据为空");
        }
        File workDir = new File(context.getCacheDir(), "stress_report");
        if (!workDir.exists() && !workDir.mkdirs()) {
            return ExportResult.failed("创建报告目录失败");
        }
        File reportFile = new File(workDir, REPORT_FILE);
        try {
            writeXlsxReport(reportFile, session);
        } catch (Exception e) {
            WLog.e(tag, "export", "write report xlsx failed : " + e.getMessage());
            return ExportResult.failed("生成Excel测试结果失败: " + e.getMessage());
        }
        String deviceName = sanitizeFileName(session.getPlan().getDeviceName());
        File zipFile = new File(context.getCacheDir(),
                "WatchTestReport_" + deviceName + "_" + FILE_TIME_FORMAT.format(new Date()) + ".zip");
        try (ZipOutputStream zipOutput = new ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(zipFile)))) {
            addFile(zipOutput, REPORT_FILE, reportFile);
            File runLogFile = null == session.getRunLog() ? null : session.getRunLog().getLogFile();
            if (null != runLogFile && runLogFile.isFile()) {
                addFile(zipOutput, RUN_LOG_FILE, runLogFile);
            }
            List<File> logFiles = findSdkLogFiles(session.getStartTime(), session.getEndTime());
            for (File logFile : logFiles) {
                addFile(zipOutput, LOG_DIR_NAME + "/" + logFile.getName(), logFile);
            }
        } catch (Exception e) {
            WLog.e(tag, "export", "zip report failed : " + e.getMessage());
            if (zipFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                zipFile.delete();
            }
            return ExportResult.failed("生成ZIP报告失败: " + e.getMessage());
        } finally {
            //noinspection ResultOfMethodCallIgnored
            reportFile.delete();
        }
        return ExportResult.success(zipFile);
    }

    /**
     * 把缓存中的 ZIP 复制到用户选择的位置
     */
    public boolean copyToUri(Context context, File zipFile, Uri uri) {
        if (null == zipFile || !zipFile.isFile() || null == uri) return false;
        try (InputStream inputStream = new FileInputStream(zipFile);
             OutputStream outputStream = context.getContentResolver().openOutputStream(uri)) {
            if (null == outputStream) return false;
            byte[] buffer = new byte[8192];
            int size;
            while ((size = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, size);
            }
            outputStream.flush();
            return true;
        } catch (Exception e) {
            WLog.e(tag, "copyToUri", "copy report failed : " + e.getMessage());
            return false;
        }
    }

    public String buildFileName(StressTestSession session) {
        String deviceName = null == session ? "device" : sanitizeFileName(session.getPlan().getDeviceName());
        return "WatchTestReport_" + deviceName + "_" + FILE_TIME_FORMAT.format(new Date()) + ".zip";
    }

    /**
     * 生成最小可用的 XLSX 文件（OOXML）。
     */
    private void writeXlsxReport(File file, StressTestSession session) throws IOException {
        try (ZipOutputStream zipOutput = new ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(file)))) {
            writeZipEntry(zipOutput, "[Content_Types].xml", buildContentTypes());
            writeZipEntry(zipOutput, "_rels/.rels", buildRootRels());
            writeZipEntry(zipOutput, "xl/workbook.xml", buildWorkbook());
            writeZipEntry(zipOutput, "xl/_rels/workbook.xml.rels", buildWorkbookRels());
            writeZipEntry(zipOutput, "xl/styles.xml", buildStyles());
            writeZipEntry(zipOutput, "xl/worksheets/sheet1.xml", buildSheet(session));
        }
    }

    private String buildContentTypes() {
        return XML_HEADER
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                + "</Types>";
    }

    private String buildRootRels() {
        return XML_HEADER
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>";
    }

    private String buildWorkbook() {
        return XML_HEADER
                + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                + "<sheets><sheet name=\"压测报告\" sheetId=\"1\" r:id=\"rId1\"/></sheets>"
                + "</workbook>";
    }

    private String buildWorkbookRels() {
        return XML_HEADER
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>";
    }

    private String buildStyles() {
        return XML_HEADER
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<fonts count=\"2\">"
                + "<font><sz val=\"11\"/><name val=\"Calibri\"/><family val=\"2\"/></font>"
                + "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/><family val=\"2\"/></font>"
                + "</fonts>"
                + "<fills count=\"2\">"
                + "<fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "</fills>"
                + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"4\">"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\">"
                + "<alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\">"
                + "<alignment vertical=\"top\" wrapText=\"1\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\">"
                + "<alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "</cellXfs>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "</styleSheet>";
    }

    private String buildSheet(StressTestSession session) {
        List<StressCaseResult> results = session.getCaseResults();
        int summaryRow = results.size() + 2;
        StringBuilder builder = new StringBuilder();
        builder.append(XML_HEADER);
        builder.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
        builder.append("<dimension ref=\"A1:H").append(summaryRow).append("\"/>");
        builder.append("<sheetViews><sheetView workbookViewId=\"0\">")
                .append("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>")
                .append("</sheetView></sheetViews>");
        builder.append("<sheetFormatPr defaultRowHeight=\"15\"/>");
        builder.append("<cols>")
                .append("<col min=\"1\" max=\"1\" width=\"8\" customWidth=\"1\"/>")
                .append("<col min=\"2\" max=\"2\" width=\"22\" customWidth=\"1\"/>")
                .append("<col min=\"3\" max=\"3\" width=\"60\" customWidth=\"1\"/>")
                .append("<col min=\"4\" max=\"4\" width=\"12\" customWidth=\"1\"/>")
                .append("<col min=\"5\" max=\"5\" width=\"12\" customWidth=\"1\"/>")
                .append("<col min=\"6\" max=\"6\" width=\"10\" customWidth=\"1\"/>")
                .append("<col min=\"7\" max=\"7\" width=\"40\" customWidth=\"1\"/>")
                .append("<col min=\"8\" max=\"8\" width=\"12\" customWidth=\"1\"/>")
                .append("</cols>");
        builder.append("<sheetData>");

        builder.append("<row r=\"1\" ht=\"24\" customHeight=\"1\">");
        builder.append(textCell("A1", STYLE_HEADER, "序号"));
        builder.append(textCell("B1", STYLE_HEADER, "测试功能"));
        builder.append(textCell("C1", STYLE_HEADER, "测试用例"));
        builder.append(textCell("D1", STYLE_HEADER, "目标次数"));
        builder.append(textCell("E1", STYLE_HEADER, "完成次数"));
        builder.append(textCell("F1", STYLE_HEADER, "是否通过"));
        builder.append(textCell("G1", STYLE_HEADER, "备注"));
        builder.append(textCell("H1", STYLE_HEADER, "测试轮次"));
        builder.append("</row>");

        for (int i = 0; i < results.size(); i++) {
            StressCaseResult result = results.get(i);
            int row = i + 2;
            boolean pass = result.getStatus() == StressCaseStatus.SUCCESS;
            builder.append("<row r=\"").append(row).append("\" ht=\"60\" customHeight=\"1\">");
            builder.append(numberCell("A" + row, STYLE_CENTER, i + 1));
            builder.append(textCell("B" + row, STYLE_WRAP, result.getSpec().getName()));
            builder.append(textCell("C" + row, STYLE_WRAP, result.getTestCase()));
            builder.append(numberCell("D" + row, STYLE_CENTER, result.getTargetCount()));
            builder.append(numberCell("E" + row, STYLE_CENTER, result.getCompletedCount()));
            builder.append(textCell("F" + row, STYLE_CENTER, pass ? "✅" : "❌"));
            builder.append(textCell("G" + row, STYLE_WRAP, buildCaseRemark(result)));
            builder.append(numberCell("H" + row, STYLE_CENTER, session.getPlan().getRounds()));
            builder.append("</row>");
        }

        //总结行：序号固定为 0，说明按行分段
        int totalCount = session.getTotalIterations();
        int completedCount = session.getCompletedIterations();
        boolean overallPass = session.getReportResult() == StressReportResult.PASS;
        int summaryHeight = Math.max(120, (results.size() + 6) * 15);
        builder.append("<row r=\"").append(summaryRow).append("\" ht=\"").append(summaryHeight).append("\" customHeight=\"1\">");
        builder.append(numberCell("A" + summaryRow, STYLE_CENTER, 0));
        builder.append(textCell("B" + summaryRow, STYLE_WRAP, "总结"));
        builder.append(textCell("C" + summaryRow, STYLE_WRAP, buildSummaryTestCase(session)));
        builder.append(numberCell("D" + summaryRow, STYLE_CENTER, totalCount));
        builder.append(numberCell("E" + summaryRow, STYLE_CENTER, completedCount));
        builder.append(textCell("F" + summaryRow, STYLE_CENTER, overallPass ? "✅" : "❌"));
        builder.append(textCell("G" + summaryRow, STYLE_WRAP, buildSummaryRemark(session)));
        builder.append(numberCell("H" + summaryRow, STYLE_CENTER, session.getPlan().getRounds()));
        builder.append("</row>");

        builder.append("</sheetData>");
        builder.append("<pageMargins left=\"0.7\" right=\"0.7\" top=\"0.75\" bottom=\"0.75\" header=\"0.3\" footer=\"0.3\"/>");
        builder.append("</worksheet>");
        return builder.toString();
    }

    private String textCell(String ref, int style, String text) {
        return "<c r=\"" + ref + "\" s=\"" + style + "\" t=\"inlineStr\"><is><t xml:space=\"preserve\">"
                + xmlEscape(text) + "</t></is></c>";
    }

    private String numberCell(String ref, int style, long value) {
        return "<c r=\"" + ref + "\" s=\"" + style + "\"><v>" + value + "</v></c>";
    }

    private String buildCaseRemark(StressCaseResult result) {
        String duration = (result.getStartTime() > 0 && result.getEndTime() > 0)
                ? formatDuration(result.getEndTime() - result.getStartTime()) : "";
        switch (result.getStatus()) {
            case SUCCESS:
                return duration.isEmpty() ? "测试完成" : "测试耗时: " + duration;
            case FAILED:
                StringBuilder failed = new StringBuilder();
                failed.append("错误码: ").append(result.getErrorCode());
                if (null != result.getMessage() && !result.getMessage().isEmpty()) {
                    failed.append("\n错误信息: ").append(result.getMessage());
                }
                if (!duration.isEmpty()) {
                    failed.append("\n测试耗时: ").append(duration);
                }
                return failed.toString();
            case CANCELED:
                return duration.isEmpty() ? "用户取消" : "用户取消\n测试耗时: " + duration;
            case RUNNING:
                return "测试中";
            case SKIPPED:
            case PENDING:
            default:
                return "未执行";
        }
    }

    /**
     * 总结说明，按行分段，避免内容过长不便浏览。
     * 设备: xxx
     * APP版本: xxxx
     * 测试内容：xxx
     * 测试时间：xxx
     * 结束原因：正常测试完成/测试失败/用户取消测试
     */
    private String buildSummaryTestCase(StressTestSession session) {
        StressTestPlan plan = session.getPlan();
        StringBuilder builder = new StringBuilder();
        builder.append("设备: ").append(plan.getDeviceName())
                .append(" (").append(plan.getDeviceAddress()).append(")").append("\n");
        builder.append("APP版本: ").append(BuildConfig.VERSION_NAME)
                .append("(").append(BuildConfig.VERSION_CODE).append(")").append("\n");
        builder.append("测试内容：").append(buildTestContent(session)).append("\n");
        builder.append("测试轮次：").append(plan.getRounds()).append("\n");
        builder.append("测试时间：").append(formatTime(session.getStartTime()))
                .append(" ~ ").append(formatTime(session.getEndTime()))
                .append(" (").append(formatDuration(session.getElapsedMs())).append(")").append("\n");
        builder.append("结束原因：").append(buildFinishReason(session));
        return builder.toString();
    }

    private String buildTestContent(StressTestSession session) {
        StressTestPlan plan = session.getPlan();
        StringBuilder builder = new StringBuilder(plan.isSingleCase() ? "单功能压测" : "多功能组合压测");
        builder.append("（").append(plan.getRounds()).append("轮）");
        for (StressTestCaseSpec spec : plan.getCases()) {
            builder.append("；").append(spec.getName()).append(" * ").append(spec.getCount());
        }
        return builder.toString();
    }

    private String buildFinishReason(StressTestSession session) {
        StressReportResult reportResult = session.getReportResult();
        if (reportResult == StressReportResult.PASS) {
            return "正常测试完成";
        }
        if (reportResult == StressReportResult.CANCELED) {
            return "用户取消测试";
        }
        for (StressCaseResult result : session.getCaseResults()) {
            if (result.getStatus() == StressCaseStatus.FAILED) {
                String message = result.getMessage();
                return "测试失败" + (null == message || message.isEmpty() ? "" : "：" + message);
            }
        }
        return "测试失败";
    }

    private String buildSummaryRemark(StressTestSession session) {
        return buildFinishReason(session);
    }

    private String xmlEscape(String text) {
        if (null == text) return "";
        StringBuilder builder = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&':
                    builder.append("&amp;");
                    break;
                case '<':
                    builder.append("&lt;");
                    break;
                case '>':
                    builder.append("&gt;");
                    break;
                case '"':
                    builder.append("&quot;");
                    break;
                case '\'':
                    builder.append("&apos;");
                    break;
                default:
                    //XML 1.0 不允许的控制字符替换为空格
                    if (c == '\t' || c == '\n' || c == '\r' || c >= 0x20) {
                        builder.append(c);
                    } else {
                        builder.append(' ');
                    }
                    break;
            }
        }
        return builder.toString();
    }

    private String formatDuration(long durationMs) {
        long totalSeconds = Math.max(0, durationMs) / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds);
    }

    private String formatTime(long time) {
        return time <= 0 ? "" : TIME_FORMAT.format(new Date(time));
    }

    /**
     * 筛选与压测时间段有交集的 SDK 日志文件。
     * SDK 日志按大小切分，文件名包含创建时间，因此跨文件时也能被包含。
     */
    private List<File> findSdkLogFiles(long startTime, long endTime) {
        List<File> result = new ArrayList<>();
        String dirPath = WatchApplication.getWatchApplication().getLogFileDir();
        if (null == dirPath || dirPath.isEmpty()) return result;
        File dir = new File(dirPath);
        File[] files = dir.listFiles();
        if (null == files) return result;
        long safeEnd = endTime <= 0 ? System.currentTimeMillis() : endTime;
        for (File file : files) {
            if (null == file || !file.isFile()) continue;
            if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".txt")) continue;
            long fileStart = parseLogFileStartTime(file.getName());
            boolean createdInRange = fileStart <= 0 || fileStart <= safeEnd;
            boolean modifiedAfterStart = file.lastModified() >= startTime;
            if (createdInRange && modifiedAfterStart) {
                result.add(file);
            }
        }
        return result;
    }

    private long parseLogFileStartTime(String fileName) {
        if (null == fileName) return 0;
        Matcher matcher = LOG_FILE_PATTERN.matcher(fileName);
        if (!matcher.find()) return 0;
        try {
            Date date = LOG_FILE_TIME_FORMAT.parse(matcher.group(1) + "." + matcher.group(2));
            return null == date ? 0 : date.getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    private void writeZipEntry(ZipOutputStream zipOutput, String name, String content) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        zipOutput.putNextEntry(entry);
        zipOutput.write(content.getBytes(StandardCharsets.UTF_8));
        zipOutput.closeEntry();
    }

    private void addFile(ZipOutputStream zipOutput, String entryName, File file) throws IOException {
        try (InputStream inputStream = new FileInputStream(file)) {
            ZipEntry entry = new ZipEntry(entryName);
            zipOutput.putNextEntry(entry);
            byte[] buffer = new byte[8192];
            int size;
            while ((size = inputStream.read(buffer)) != -1) {
                zipOutput.write(buffer, 0, size);
            }
            zipOutput.closeEntry();
        }
    }

    private String sanitizeFileName(String name) {
        if (null == name || name.isEmpty()) return "device";
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    /**
     * 导出结果
     */
    public static class ExportResult {
        private final File zipFile;
        private final String error;

        private ExportResult(@Nullable File zipFile, @Nullable String error) {
            this.zipFile = zipFile;
            this.error = error;
        }

        public static ExportResult success(File zipFile) {
            return new ExportResult(zipFile, null);
        }

        public static ExportResult failed(String error) {
            return new ExportResult(null, error);
        }

        public boolean isSuccess() {
            return null != zipFile && null == error;
        }

        @Nullable
        public File getZipFile() {
            return zipFile;
        }

        @Nullable
        public String getError() {
            return error;
        }
    }
}
