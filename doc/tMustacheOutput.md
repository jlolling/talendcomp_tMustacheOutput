# tMustacheOutput

Talend component to render text documents from the rows of a flow with a [Mustache](https://mustache.github.io/) template: text, CSV, HTML, XML, JSON, SQL or any other text format.

> **Applies to:** component version 1.5 (`pom.xml`), code state December 2026.

## Contents

1. [How it works](#how-it-works)
2. [Installation](#installation)
3. [Quick start](#quick-start)
4. [Basic settings](#basic-settings)
5. [Schema](#schema)
6. [Templates](#templates)
7. [Return values](#return-values)
8. [Scenarios](#scenarios)
9. [Known limitations](#known-limitations)
10. [Troubleshooting](#troubleshooting)

## How it works

Mustache is a template language without logic: no conditions with expressions, no loops with counters, only values, sections and lists. This keeps the templates simple. The specification is the [Mustache manual](https://mustache.github.io/mustache.5.html), a good introduction is [The Ultimate Mustache Tutorial](https://www.bersling.com/2017/09/22/the-ultimate-mustache-tutorial/). The component uses the library [mustache.java](https://github.com/spullara/mustache.java).

Every incoming row becomes a set of values: the column names of the schema are the names in the template. The value of a column is converted to text when it is set (see [Schema](#schema)).

The component works in one of two modes:

| Mode | Result |
|---|---|
| **One document at the end of the flow** | All rows are collected in a list, the *root list*. After the last row the template is rendered once. The document is in the return value `OUTPUT_DOCUMENT`. |
| **One document per input row** | Every row is rendered at once. The document is written into `OUTPUT_DOCUMENT` and, if an output flow is connected, into a column of the output flow. |

The template is compiled once and kept for the next rows. A template that changes from row to row (for example from a column or a `globalMap` value) is compiled once per distinct text.

## Installation

- Since version 1.5 the component is built for **Java 17**. It needs a Talend Studio and a job runtime with Java 17 (Talend 8 or [Talaxie](https://talaxie.github.io/)).
- Download the component from the [Releases](https://github.com/jlolling/talendcomp_tMustacheOutput/releases) of the project, or build it with `mvn install` (folder `target/components/tMustacheOutput`).
- Copy the folder `tMustacheOutput` into the user component folder of your Studio.
- The component is in the palette under **Processing/Fields**.

## Quick start

1. Connect a flow (for example `tFixedFlowInput` or a database input) to `tMustacheOutput`.
2. **Mustache Template:** `"{{#items}}Name: {{name}}\n{{/items}}"`. The columns of the schema are used by their names.
3. Keep the mode **One document at the end of the flow** and the root list `"items"`.
4. In the next subjob (*OnSubjobOk*) print the result with a `tJava`:
   `System.out.println((String) globalMap.get("tMustacheOutput_1_OUTPUT_DOCUMENT"));`

## Basic settings

The column *Input* names the kind of field:

| Input | Meaning |
|---|---|
| **Java code** (type) | Text field. The content is put into the generated job code as a Java expression of the given type: text in double quotes (`"items"`). Context variables, `globalMap` values and method calls are possible (`context.template`). |
| **Check box** | On or off. Fixed when the job code is generated. |
| **List** | A choice of fixed values. Fixed when the job code is generated. |
| **Column** | A column of the output schema. |

| Setting (UI label) | Internal name | Input | Required | Default | Description |
|---|---|---|---|---|---|
| Schema | `SCHEMA` | Schema | yes | – | Columns of the input flow (and of the output flow, see [Schema](#schema)). |
| Mustache Template | `TEMPLATE` | Java code (String) | yes | `"{{#items}}\nName: {{name}}\nPrice: {{price}}\n Feature: {{feature}}{{/items}}"` | The template. See [Templates](#templates). |
| Fail if template has fields not exists in the schema | `STRICT` | Check box | | on | On: rendering fails if the template uses a value name that is not a column of the schema (for example a typo or a template for another job). Off: unknown names are rendered as empty text. Only plain values (`{{name}}`, `{{{name}}}`) are checked, not sections. |
| Choose mode for the rendering | `OUTPUT_STRUCTURE` | List | yes | One document at the end of the flow | `ONE_DOCUMENT` (*One document at the end of the flow*) or `DOCUMENT_PER_INPUT_ROW` (*One document per input row*). See [How it works](#how-it-works). |
| Name of the root list | `ROOT_NAME` | Java code (String) | yes | `"items"` | Only in mode *One document at the end of the flow*: the name of the list with all rows, used in the template as section `{{#items}} ... {{/items}}`. |
| Name of the output column | `OUTPUT_COLUMN` | Column | yes | – | Only in mode *One document per input row*: the column of the output flow that gets the document. It should be a `String` column that is not part of the input schema. |
| Locale for numbers | `NUMBER_LOCALE` | Java code (String) | yes | `"en_GB"` | Locale for the decimal separator and the grouping of numbers, as `language_COUNTRY` (`"de_DE"`, `"en_GB"`) or only the language (`"de"`). Empty means `en_US`. Up to version 1.4 the default was `"en_UK"`, which is no real locale (the country code is `GB`) but gives the same English format; jobs keep their stored value. |

There are no advanced settings besides the release label.

## Schema

The schema is the input schema. The output flow is optional:

- **Mode one document at the end of the flow:** without output flow the component is the end of the flow. With an output flow every input row is passed on: the columns with the same name are copied.
- **Mode one document per input row:** the output flow carries the document in the column chosen as *Name of the output column*. All other columns with the same name as an input column are copied. Without output flow the rows are rendered as well (since version 1.5): the template is checked for every row and `OUTPUT_DOCUMENT` has the document of the last row.

How the values are converted to text:

| Type | Text |
|---|---|
| `String` | unchanged |
| `Integer`, `Long`, `Short`, `Float`, `Double`, `BigDecimal` | formatted with the *Locale for numbers*. The **precision** of the column is the maximum number of decimal places (precision empty or 0: no decimal places). The thousands **grouping** is only used if the **comment** of the column contains the word `grouping`. |
| `Date` | formatted with the **date pattern** of the column (for example `"dd-MM-yyyy"`). Without pattern: `Date.toString()`. |
| other types (`Boolean`, `Byte`, `Character`, `Object` ...) | `toString()` |
| `null` | empty text if the column is nullable. If the column is **not nullable**, a `null` value stops the job with `Found null value in not nullable column: <column>`. |

## Templates

The template is a Java expression of type `String`, like the query of a database input component.

- Line breaks can be written as `\n` inside the string, or entered as real line breaks in the field. A real line break inside the quotes becomes a line break of the template:

  ```
  "Name: {{name}}
    Price: {{price}}"
  ```

  This is translated into `"Name: {{name}}\n" + "  Price: {{price}}"`. Do not break lines outside of string literals (for example between `"a" +` and `"b"`); write such an expression in one line or take the template from a context variable.
- Double quotes in the template must be escaped: `\"`.
- The template can come from a context variable or `globalMap`, for example read from a file before with `tFileInputRaw`: `(String) globalMap.get("template")`.

The main Mustache tags:

| Tag | Meaning |
|---|---|
| `{{name}}` | value of the column `name`, **HTML escaped**: `&`, `<`, `>`, `"`, `'`, `=` and `` ` `` are written as HTML entities (`&amp;` ...). This is the right tag for values in HTML documents: special characters in the data cannot break the page. |
| `{{{name}}}` or `{{& name}}` | value of the column `name`, **unchanged**. Use this for columns that already contain HTML (for example a fragment rendered before), and for formats other than HTML (text, CSV, JSON, SQL). |
| `{{#items}} ... {{/items}}` | in mode *one document*: repeats the content for every row of the root list. Inside, `{{name}}` is the value of the current row. |
| `{{#name}} ... {{/name}}` | shows the content only if the value is not empty (every non-empty text, including `"false"`, counts as set). |
| `{{^name}} ... {{/name}}` | shows the content only if the value is empty (`null` in a nullable column). |
| `{{! comment }}` | comment, not rendered. |

In mode *one document*, a value outside the root list has the value of the **last row**: `"Last: {{name}}\n{{#items}}{{name}};{{/items}}"` renders `Last: Lolling` followed by all names.

## Return values

| Name | Type | Available | Description |
|---|---|---|---|
| `NB_LINE` | Integer | after | Number of input rows. |
| `OUTPUT_DOCUMENT` | String | after / per row | The rendered document. Mode *one document*: set at the end of the component. Mode *one document per row*: the document of the current (finally: the last) row. |
| `ERROR_MESSAGE` | String | after | The error message if compiling or rendering the template failed. |

Read them with `((String) globalMap.get("tMustacheOutput_1_OUTPUT_DOCUMENT"))`.

## Scenarios

### Render all rows into one document

All generated rows are rendered into one document, which a `tJava` in the next subjob prints.

![Job design and settings for one document](tMustacheOutput_jobdesign_one_doc_at_the_end.png)

The names in the template must match the column names of the schema. The schema may have more columns than the template uses. Template:

```
"Last Name: {{name}}\n{{#items}}\n Date: {{date}}\n Name: {{name}}\n  Price: {{price}}\n  Feature: {{feature}}\n{{/items}}"
```

The test data (`tFixedFlowInput` *generate data*):

![Generate the test data](tMustacheOutput_jobdesign_one_doc_at_the_end_1_generate_data.png)

Print the result in the next subjob:

![Print the document with tJava](tMustacheOutput_jobdesign_one_doc_at_the_end_2_print.png)

Output:

```
Last Name: Lolling
 Date: 24-05-2019
 Name: Jan
  Price: 12345.68
  Feature: Feature1
 Date: 24-05-2019
 Name: Lolling
  Price: 22345.68
  Feature: Feature2
```

`Last Name` is outside of the list and therefore shows the value of the last row.

![Console output](tMustacheOutput_jobdesign_one_doc_at_the_end_3_sysout_result.png)

### Render one document per row

Every row is rendered at once into the output column `result` and passed on to a `tLogRow`.

![Job design for one document per row](tMustacheOutput_jobdesign_one_document_per_input_row.png)

The test data:

![Generate the test data](tMustacheOutput_jobdesign_one_document_per_input_row_1_generate.png)

Output:

![Result in tLogRow](tMustacheOutput_jobdesign_one_document_per_input_row_2_output.png)

```
.-------+------------------------------------------------------------------.
|                            Row by row results                            |
|=------+-----------------------------------------------------------------=|
|name   |result                                                            |
|=------+-----------------------------------------------------------------=|
|Jan    |Name: Jan  Price: 12345.68  Feature: Feature1 Date: 24-05-2019    |
|Lolling|Name: Lolling  Price: 22345.68  Feature: Feature2 Date: 24-05-2019|
'-------+------------------------------------------------------------------'
```

## Known limitations

- Only one input flow; the rows are flat. Nested lists (for example orders per customer) cannot be built from one flow. Render the inner part per row first and insert it with `{{{column}}}`.
- In mode *one document* all rows are kept in memory until the end of the flow.
- In mode *one document per input row* without output flow only the document of the last row is kept (`OUTPUT_DOCUMENT`). Up to version 1.4 nothing was rendered in this case.
- Partials (`{{> name}}`) are loaded by mustache.java from the class path or the working directory of the job, not from the component.
- The thousands grouping is switched on by the column comment only, there is no setting for it.

## Troubleshooting

| Message | Cause and solution |
|---|---|
| `Failed to get value for <name> @[template:<line>]` (caused by `Input column with name: <name> not found in data row, but expected in template!`) | The template uses a name that is not a column of the schema. Correct the template or the schema, or switch off *Fail if template has fields not exists in the schema*. |
| `Found null value in not nullable column: <column>` | A `null` value in a column that is not nullable. Make the column nullable (then it is rendered as empty text) or fill the value before. |
| `Mustache template cannot be null or empty` | The template expression is empty or `null` at runtime, for example an unset context variable. |
| `Compile template: ... failed: ...` | Syntax error in the template, for example a section that is not closed (`{{#items}}` without `{{/items}}`). |
| Characters like `&amp;` or `&lt;` in a result that is not HTML, or HTML markup of a column shown as text | `{{name}}` escapes HTML. Use `{{{name}}}` for these columns. |
| Compile error of the job near the template | The template expression is no valid Java: unescaped `"` inside the text, or a line break outside of the string literals. See [Templates](#templates). |
