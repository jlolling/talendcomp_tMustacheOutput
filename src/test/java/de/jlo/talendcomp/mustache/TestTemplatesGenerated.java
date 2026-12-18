package de.jlo.talendcomp.mustache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.BeforeClass;
import org.junit.Test;
import org.talend.core.model.metadata.IMetadataColumn;
import org.talend.core.model.metadata.types.JavaTypesManager;

import de.jlo.talendcomp.javajet.JavaSourceCompiler;
import de.jlo.talendcomp.javajet.JetComponent;
import de.jlo.talendcomp.javajet.mock.FakeConnection;
import de.jlo.talendcomp.javajet.mock.FakeMetadataColumn;
import de.jlo.talendcomp.javajet.mock.FakeMetadataTable;
import de.jlo.talendcomp.javajet.mock.FakeNode;
import de.jlo.talendcomp.javajet.mock.FakeProcess;

/**
 * Generates the job code from the real templates of tMustacheOutput (mock-talend-javajet),
 * compiles and runs it, in both modes.
 *
 * <pre>
 * tFixedFlowInput_1 --row1--&gt; tMustacheOutput_1 [--row2--&gt; tLogRow_1]
 * </pre>
 *
 * Input schema: name (String), price (Double, precision 2), amount (Integer), date (Date, not nullable) and feature (String).
 */
public class TestTemplatesGenerated {

	/**
	 * Implemented by the compiled job class. A row is an Object[] with the values in schema order.
	 */
	public interface MustacheJob {

		Map<String, Object> getGlobalMap();

		/**
		 * Runs begin, main per row and end.
		 * @return the rows of the output flow (empty without output flow)
		 */
		List<Object[]> run(List<Object[]> rows) throws Exception;

	}

	private static JetComponent component;
	private static final SimpleDateFormat DF = new SimpleDateFormat("yyyy-MM-dd");

	@BeforeClass
	public static void loadComponent() {
		component = JetComponent.load(Paths.get("src/main/components/tMustacheOutput"));
	}

	private static FakeMetadataTable inputSchema(String datePattern) {
		return new FakeMetadataTable("input")
				.addColumn("name", "id_String", true)
				.addColumn(new FakeMetadataColumn("price", "id_Double").precision(2).comment("with grouping"))
				.addColumn("amount", "id_Integer", true)
				.addColumn(new FakeMetadataColumn("date", "id_Date").pattern(datePattern).nullable(false))
				.addColumn("feature", "id_String", true);
	}

	private static Object[] row(String name, Double price, Integer amount, String date, String feature) throws Exception {
		return new Object[] { name, price, amount, date != null ? DF.parse(date) : null, feature };
	}

	/**
	 * Builds the job.
	 * @param mode ONE_DOCUMENT or DOCUMENT_PER_INPUT_ROW
	 * @param template the value of the template field (Java expression)
	 * @param withOutput connects an output flow row2 with the input columns and the column result
	 * @param params further parameters: name, value, name, value ...
	 */
	private static MustacheJob createJob(String mode, String template, FakeMetadataTable input, boolean withOutput, Object... params) throws Exception {
		FakeProcess process = new FakeProcess("mustache_job");
		FakeNode source = process.addNode(new FakeNode("tFixedFlowInput_1", "tFixedFlowInput")).setSchema(input.copy("tFixedFlowInput_1"));
		FakeNode node = process.addNode(component.createNode("tMustacheOutput_1"));
		FakeMetadataTable output = input.copy("tMustacheOutput_1");
		if (withOutput) {
			output.addColumn("result", "id_String", true);
		}
		node.setSchema(output);
		node.setParam("OUTPUT_STRUCTURE", mode);
		if (template != null) {
			node.setParam("TEMPLATE", template);
		}
		for (int i = 0; i < params.length; i += 2) {
			node.setParam((String) params[i], params[i + 1]);
		}
		FakeConnection.connect(source, node, "row1");
		if (withOutput) {
			FakeNode target = process.addNode(new FakeNode("tLogRow_1", "tLogRow")).setSchema(output.copy("tLogRow_1"));
			FakeConnection.connect(node, target, "row2");
		}
		String className = "MustacheJob" + System.nanoTime();
		StringBuilder src = new StringBuilder();
		src.append("package jobgen;\n");
		src.append("public class ").append(className).append(" implements ").append(MustacheJob.class.getCanonicalName()).append(" {\n");
		src.append("public final java.util.Map<String, Object> globalMap = new java.util.HashMap<>();\n");
		src.append("public java.util.Map<String, Object> getGlobalMap() { return globalMap; }\n");
		src.append(rowStruct("row1", input));
		if (withOutput) {
			src.append(rowStruct("row2", output));
		}
		src.append("public java.util.List<Object[]> run(java.util.List<Object[]> rows) throws Exception {\n");
		src.append("java.util.List<Object[]> result = new java.util.ArrayList<>();\n");
		if (withOutput) {
			// Studio creates the struct of an output flow once per subjob
			src.append("row2Struct row2 = new row2Struct();\n");
		}
		src.append(component.generate(JetComponent.BEGIN, node));
		src.append("for (Object[] values : rows) {\n");
		src.append("row1Struct row1 = new row1Struct();\n");
		int i = 0;
		for (IMetadataColumn col : input.getListColumns()) {
			src.append("row1.").append(col.getLabel()).append(" = (")
					.append(JavaTypesManager.getTypeToGenerate(col.getTalendType(), true)).append(") values[").append(i++).append("];\n");
		}
		src.append(component.generate(JetComponent.MAIN, node));
		if (withOutput) {
			src.append("result.add(new Object[] {");
			for (IMetadataColumn col : output.getListColumns()) {
				src.append("row2.").append(col.getLabel()).append(", ");
			}
			src.append("});\n");
		}
		src.append("}\n");
		src.append(component.generate(JetComponent.END, node));
		src.append("return result;\n");
		src.append("}\n");
		src.append("}\n");
		Class<?> jobClass;
		try {
			jobClass = new JavaSourceCompiler().compile("jobgen." + className, src.toString());
		} catch (RuntimeException e) {
			throw new IllegalStateException(e.getMessage() + "\n----- generated job:\n" + withLineNumbers(src.toString()), e);
		}
		return (MustacheJob) jobClass.getDeclaredConstructor().newInstance();
	}

	/**
	 * The row class as Studio generates it (rowXStruct).
	 */
	private static String rowStruct(String connName, FakeMetadataTable table) {
		StringBuilder sb = new StringBuilder("public static class " + connName + "Struct {\n");
		for (IMetadataColumn col : table.getListColumns()) {
			sb.append("  public ").append(JavaTypesManager.getTypeToGenerate(col.getTalendType(), col.isNullable()))
					.append(' ').append(col.getLabel()).append(";\n");
		}
		return sb.append("}\n").toString();
	}

	private static String withLineNumbers(String source) {
		StringBuilder sb = new StringBuilder();
		String[] lines = source.split("\n");
		for (int i = 0; i < lines.length; i++) {
			sb.append(String.format("%4d ", i + 1)).append(lines[i]).append('\n');
		}
		return sb.toString();
	}

	private static List<Object[]> twoRows() throws Exception {
		return Arrays.asList(
				row("Jan", 12345.678, 3, "2019-05-24", "Feature1"),
				row("Lolling", 22345.678, null, "2019-05-25", "Feature2"));
	}

	@Test
	public void testOneDocumentWithDefaultTemplate() throws Exception {
		MustacheJob job = createJob("ONE_DOCUMENT", null, inputSchema("\"dd-MM-yyyy\""), false);
		job.run(twoRows());
		String expected = "Name: Jan\nPrice: 12,345.68\n Feature: Feature1"
				+ "Name: Lolling\nPrice: 22,345.68\n Feature: Feature2";
		assertEquals(expected, job.getGlobalMap().get("tMustacheOutput_1_OUTPUT_DOCUMENT"));
		assertEquals(2, job.getGlobalMap().get("tMustacheOutput_1_NB_LINE"));
	}

	@Test
	public void testOneDocumentFieldOutsideListHasLastValue() throws Exception {
		String template = "\"Last: {{name}}\\n{{#rows}}{{name}} {{date}} {{amount}};{{/rows}}\"";
		MustacheJob job = createJob("ONE_DOCUMENT", template, inputSchema("\"dd.MM.yyyy\""), false,
				"ROOT_NAME", "\"rows\"");
		job.run(twoRows());
		assertEquals("Last: Lolling\nJan 24.05.2019 3;Lolling 25.05.2019 ;",
				job.getGlobalMap().get("tMustacheOutput_1_OUTPUT_DOCUMENT"));
	}

	@Test
	public void testOneDocumentNumberLocale() throws Exception {
		String template = "\"{{#items}}{{price}};{{/items}}\"";
		MustacheJob job = createJob("ONE_DOCUMENT", template, inputSchema("\"dd-MM-yyyy\""), false,
				"NUMBER_LOCALE", "\"de_DE\"");
		job.run(twoRows());
		assertEquals("12.345,68;22.345,68;", job.getGlobalMap().get("tMustacheOutput_1_OUTPUT_DOCUMENT"));
	}

	@Test
	public void testOneDocumentNoRows() throws Exception {
		MustacheJob job = createJob("ONE_DOCUMENT", null, inputSchema("\"dd-MM-yyyy\""), false);
		job.run(new ArrayList<Object[]>());
		assertEquals("", job.getGlobalMap().get("tMustacheOutput_1_OUTPUT_DOCUMENT"));
		assertEquals(0, job.getGlobalMap().get("tMustacheOutput_1_NB_LINE"));
	}

	@Test
	public void testOneDocumentWithOutputFlowPassesRowsThrough() throws Exception {
		MustacheJob job = createJob("ONE_DOCUMENT", null, inputSchema("\"dd-MM-yyyy\""), true);
		List<Object[]> out = job.run(twoRows());
		assertEquals(2, out.size());
		assertEquals("Jan", out.get(0)[0]);
		assertEquals("Lolling", out.get(1)[0]);
		assertEquals("Feature2", out.get(1)[4]);
	}

	@Test
	public void testDocumentPerRow() throws Exception {
		String template = "\"Name: {{name}} Price: {{price}} Date: {{date}}\"";
		MustacheJob job = createJob("DOCUMENT_PER_INPUT_ROW", template, inputSchema("\"dd-MM-yyyy\""), true,
				"OUTPUT_COLUMN", "result");
		List<Object[]> out = job.run(twoRows());
		assertEquals(2, out.size());
		assertEquals("Jan", out.get(0)[0]);
		assertEquals("Name: Jan Price: 12,345.68 Date: 24-05-2019", out.get(0)[5]);
		assertEquals("Name: Lolling Price: 22,345.68 Date: 25-05-2019", out.get(1)[5]);
		assertEquals("Name: Lolling Price: 22,345.68 Date: 25-05-2019", job.getGlobalMap().get("tMustacheOutput_1_OUTPUT_DOCUMENT"));
		assertEquals(2, job.getGlobalMap().get("tMustacheOutput_1_NB_LINE"));
	}

	/**
	 * Without output flow every row is rendered too, OUTPUT_DOCUMENT has the document of the last row.
	 */
	@Test
	public void testDocumentPerRowWithoutOutputFlow() throws Exception {
		String template = "\"Name: {{name}}\"";
		MustacheJob job = createJob("DOCUMENT_PER_INPUT_ROW", template, inputSchema("\"dd-MM-yyyy\""), false);
		List<Object[]> out = job.run(twoRows());
		assertEquals(0, out.size());
		assertEquals("Name: Lolling", job.getGlobalMap().get("tMustacheOutput_1_OUTPUT_DOCUMENT"));
		assertEquals(2, job.getGlobalMap().get("tMustacheOutput_1_NB_LINE"));
	}

	/**
	 * Strict mode also checks the rows without output flow, because they are rendered.
	 */
	@Test
	public void testDocumentPerRowWithoutOutputFlowStrict() throws Exception {
		String template = "\"Name: {{unknown_field}}\"";
		MustacheJob job = createJob("DOCUMENT_PER_INPUT_ROW", template, inputSchema("\"dd-MM-yyyy\""), false);
		try {
			job.run(twoRows());
			fail("unknown_field must fail in strict mode");
		} catch (Exception e) {
			assertTrue(e.getMessage(), e.getMessage().contains("unknown_field"));
		}
	}

	/**
	 * A template entered over several lines in the memo field: the line breaks belong to the template.
	 */
	@Test
	public void testMultiLineTemplate() throws Exception {
		String template = "\"Name: {{name}}\n  Feature: {{feature}}\"";
		MustacheJob job = createJob("DOCUMENT_PER_INPUT_ROW", template, inputSchema("\"dd-MM-yyyy\""), true,
				"OUTPUT_COLUMN", "result");
		List<Object[]> out = job.run(twoRows());
		assertEquals("Name: Jan\n  Feature: Feature1", out.get(0)[5]);
	}

	@Test
	public void testStrictFailsOnUnknownField() throws Exception {
		String template = "\"{{#items}}{{name}} {{unknown_field}}{{/items}}\"";
		MustacheJob job = createJob("ONE_DOCUMENT", template, inputSchema("\"dd-MM-yyyy\""), false);
		try {
			job.run(twoRows());
			fail("unknown_field must fail in strict mode");
		} catch (Exception e) {
			assertTrue(e.getMessage(), e.getMessage().contains("unknown_field"));
			assertTrue(job.getGlobalMap().get("tMustacheOutput_1_ERROR_MESSAGE") != null);
		}
	}

	@Test
	public void testNotStrictIgnoresUnknownField() throws Exception {
		String template = "\"{{#items}}{{name}}{{unknown_field}};{{/items}}\"";
		MustacheJob job = createJob("ONE_DOCUMENT", template, inputSchema("\"dd-MM-yyyy\""), false,
				"STRICT", false);
		job.run(twoRows());
		assertEquals("Jan;Lolling;", job.getGlobalMap().get("tMustacheOutput_1_OUTPUT_DOCUMENT"));
	}

	/**
	 * A date column without pattern in the schema is rendered with Date.toString().
	 */
	@Test
	public void testDateColumnWithoutPattern() throws Exception {
		String template = "\"{{#items}}{{name}} {{{date}}};{{/items}}\"";
		MustacheJob job = createJob("ONE_DOCUMENT", template, inputSchema(null), false);
		job.run(twoRows());
		assertEquals("Jan " + DF.parse("2019-05-24") + ";Lolling " + DF.parse("2019-05-25") + ";",
				job.getGlobalMap().get("tMustacheOutput_1_OUTPUT_DOCUMENT"));
	}

	/**
	 * Mustache escapes HTML in {{field}}, {{{field}}} writes the value unchanged.
	 */
	@Test
	public void testHtmlEscaping() throws Exception {
		String template = "\"{{name}}|{{{name}}}\"";
		MustacheJob job = createJob("DOCUMENT_PER_INPUT_ROW", template, inputSchema("\"dd-MM-yyyy\""), true,
				"OUTPUT_COLUMN", "result");
		List<Object[]> out = job.run(Arrays.<Object[]>asList(row("A & <B>", 1.0, 1, "2019-05-24", "f")));
		assertEquals("A &amp; &lt;B&gt;|A & <B>", out.get(0)[5]);
	}

	@Test
	public void testNullInNotNullableColumnFails() throws Exception {
		MustacheJob job = createJob("ONE_DOCUMENT", null, inputSchema("\"dd-MM-yyyy\""), false);
		try {
			job.run(Arrays.<Object[]>asList(row("Jan", 1.0, 1, null, "f")));
			fail("null in the not nullable column date must fail");
		} catch (Exception e) {
			assertTrue(e.getMessage(), e.getMessage().contains("date"));
		}
	}

}
