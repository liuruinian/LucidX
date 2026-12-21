package com.lucidx.codegen;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import freemarker.core.TemplateClassResolver;
import freemarker.template.Configuration;
import freemarker.template.TemplateException;
import freemarker.template.TemplateExceptionHandler;

import static com.lucidx.codegen.Ownership.A;
import static com.lucidx.codegen.Ownership.B;
import static com.lucidx.codegen.Ownership.C;

final class SliceTemplates {
    private final Configuration engine;

    SliceTemplates() {
        engine = new Configuration(Configuration.VERSION_2_3_34);
        engine.setClassForTemplateLoading(SliceTemplates.class, "/templates");
        engine.setDefaultEncoding(StandardCharsets.UTF_8.name());
        engine.setInterpolationSyntax(Configuration.SQUARE_BRACKET_INTERPOLATION_SYNTAX);
        engine.setNewBuiltinClassResolver(TemplateClassResolver.ALLOWS_NOTHING_RESOLVER);
        engine.setAPIBuiltinEnabled(false);
        engine.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        engine.setLogTemplateExceptions(false);
        engine.setLocale(Locale.ROOT);
        engine.setNumberFormat("computer");
    }

    List<Artifact> render(Manifest spec) throws IOException {
        var model = TemplateModel.of(spec);
        List<Artifact> output = new ArrayList<>();
        String module = "lucidx-services/lucidx-" + spec.service() + "/";
        String pkg = "java/" + spec.packageName().replace('.', '/') + "/";
        String main = module + "src/main/" + pkg;
        String tests = module + "src/test/" + pkg;
        String entity = spec.entity();

        output.add(render(A, main + "domain/model/entity/" + entity + ".java", "Entity", model));
        output.add(render(B, main + "domain/model/entity/" + entity + "Rules.java", "Rules", model));
        if (!spec.standalone()) {
            output.add(render(A, main + "domain/model/entity/" + entity + "Fields.java", "Fields", model));
        }
        output.add(render(A, main + "domain/gateway/" + entity + "Gateway.java", "Gateway", model));
        output.add(render(A, main + "app/dto/" + entity + "SaveCmd.java", "SaveCmd", model));
        output.add(render(A, main + "app/dto/" + entity + "PageQuery.java", "PageQuery", model));
        output.add(render(A, main + "app/vo/" + entity + "VO.java", "VO", model));
        output.add(render(A, main + "app/service/" + entity + "CommandService.java", "CommandService", model));
        output.add(render(A, main + "app/service/" + entity + "QueryService.java", "QueryService", model));
        output.add(render(A, main + "adapter/web/" + entity + "Controller.java", "Controller", model));
        output.add(render(A, main + "infrastructure/config/" + entity + "Configuration.java", "Configuration", model));
        output.add(render(A, main + "infrastructure/dataobject/" + entity + "DO.java", "DO", model));
        output.add(render(A, main + "infrastructure/mapper/" + entity + "Mapper.java", "Mapper", model));
        output.add(render(A, main + "infrastructure/converter/" + entity + "Converter.java", "Converter", model));
        output.add(render(A, main + "infrastructure/gateway/impl/" + entity + "GatewayImpl.java", "GatewayImpl", model));
        output.add(render(A, tests + "domain/model/entity/" + entity + "Test.java", "EntityTest", model));
        output.add(render(A, tests + "adapter/web/" + entity + "AuthorizationTest.java", "AuthorizationTest", model));
        if (spec.standalone()) {
            standalone(output, spec, module, main, tests, model);
        } else {
            output.add(render(A, tests + "app/" + entity + "IntegrationTest.java", "IntegrationTest", model));
        }

        output.add(render(C, spec.migration(), "migration.sql", model));
        output.add(render(C, spec.seed(), "seed.sql", model));
        String ui = "lucidx-fe/src/";
        String view = ui + "views" + spec.route() + "/";
        output.add(render(A, ui + "types/" + spec.domain() + ".ts", "types.ts", model));
        output.add(render(A, ui + "api/" + spec.domain() + ".ts", "api.ts", model));
        output.add(render(A, view + "index.vue", "index.vue", model));
        output.add(render(B, view + entity + "Tools.vue", "Tools.vue", model));
        output.add(render(A, view + "form.ts", "form.ts", model));
        output.add(render(A, view + entity + "Form.vue", "Form.vue", model));
        output.add(render(A, view + entity + "Filter.vue", "Filter.vue", model));
        output.add(render(A, view + entity + ".spec.ts", "view.spec.ts", model));
        return List.copyOf(output);
    }

    private void standalone(List<Artifact> files, Manifest spec, String module, String main, String tests,
                            Map<String, Object> model) throws IOException {
        String api = "lucidx-api/lucidx-api-" + spec.domain() + "/";
        String contract = api + "src/main/java/com/lucidx/api/" + spec.domain() + "/";
        String entity = spec.entity();
        files.add(render(C, api + "pom.xml", "contract-pom.xml", model));
        files.add(render(A, contract + entity + "Summary.java", "Summary", model));
        files.add(render(A, contract + entity + "Fields.java", "Fields", model));
        files.add(render(A, contract + entity + "Registration.java", "Registration", model));
        files.add(render(A, contract + "Remote" + entity + "Service.java", "RemoteService", model));
        files.add(render(A, contract + "fallback/Remote" + entity + "ServiceFallbackFactory.java", "Fallback", model));
        String apiTests = api + "src/test/java/com/lucidx/api/" + spec.domain() + "/";
        files.add(render(A, apiTests + entity + "ContractTest.java", "ContractTest", model));
        files.add(render(C, module + "pom.xml", "service-pom.xml", model));
        files.add(render(A, main + entity + "Application.java", "Application", model));
        files.add(render(A, main + "adapter/internal/Internal" + entity + "Controller.java", "InternalController", model));
        files.add(render(A, main + "infrastructure/config/" + entity + "Policies.java", "Policies", model));
        files.add(render(A, main + "infrastructure/config/" + entity + "Audit.java", "Audit", model));
        files.add(render(A, tests + "adapter/internal/Internal" + entity + "Test.java", "InternalTest", model));
        files.add(render(C, module + "src/main/resources/application.yaml", "application.yaml", model));
        files.add(render(A, tests + entity + "ArchitectureTest.java", "ArchitectureTest", model));
        files.add(render(A, tests + "infrastructure/config/" + entity + "PoliciesTest.java", "PoliciesTest", model));
        files.add(render(A, tests + "app/" + entity + "IntegrationTest.java", "StandaloneIntegrationTest", model));
        files.add(render(C, module + "INTEGRATION.md", "integration.md", model));
    }

    private Artifact render(Ownership owner, String path, String template, Map<String, Object> model) throws IOException {
        var source = new StringWriter();
        try {
            engine.getTemplate(template + ".ftl.txt").process(model, source);
        } catch (TemplateException failure) {
            throw new IOException("渲染失败 · " + template, failure);
        }
        return new Artifact(owner, path, source.toString().replace("\r\n", "\n").stripTrailing() + "\n");
    }
}
