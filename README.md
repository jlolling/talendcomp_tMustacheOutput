# Talend component tMustacheOutput

Renders text documents (text, CSV, HTML, XML, JSON, SQL ...) from the rows of a flow with a [Mustache](https://mustache.github.io/) template: one document for all rows, or one document per row.

## Documentation

- [tMustacheOutput](doc/tMustacheOutput.md): modes, settings, templates, scenarios

## Compatibility

The component works with Talend Studio and with [Talaxie](https://talaxie.github.io/) ([talaxie.deilink.fr](https://talaxie.deilink.fr)), the open source alternative to Talend Studio.
Since version 1.5 the component is built for Java 17 and therefore needs a Studio and job runtime with Java 17 (Talend 8 or Talaxie).

Please download the component ONLY from the Releases section on the right side of this overview page.

## Build and tests

```bash
mvn clean install       # test, assemble the component into target/components
```

- `TestMustacheHelper`: the runtime library.
- `TestTemplates`: translates and compiles the javajet templates and generates them with the default settings ([mock-talend-javajet](https://github.com/jlolling/mock-talend-javajet)).
- `TestTemplatesGenerated`: generates the job code for both modes from the real templates, compiles and runs it.
