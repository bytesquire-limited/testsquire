package com.bytesquire.testsquire.testing.core;

import com.bytesquire.testsquire.testing.UiStep;
import com.microsoft.playwright.*;
import java.util.List;

public class UiExecutor {

    private final ExecutionContext context;
    private final VariableResolver resolver;

    private static Playwright playwright;
    private static Browser browser;
    private static Page page;

    public UiExecutor(ExecutionContext context) {
        this.context = context;
        this.resolver = new VariableResolver(context);
        init();
    }

    private void init() {
        if (playwright == null) {
            playwright = Playwright.create();
            browser = playwright.chromium().launch(
                    new BrowserType.LaunchOptions().setHeadless(false)
            );
            page = browser.newPage();
        }
    }

    public void execute(String testId, List<UiStep> steps) {

        for (UiStep step : steps) {

            String action = step.getAction();

            switch (action) {

                case "open" -> {
                    String url = resolver.resolveString(step.getUrl());
                    page.navigate(url);
                    System.out.println("🌐 Open: " + url);
                }

                case "type" -> {
                    String value = resolver.resolveString(step.getValue());
                    page.fill(step.getSelector(), value);
                    System.out.println("⌨️ Type: " + step.getSelector());
                }

                case "click" -> {
                    page.click(step.getSelector());
                    System.out.println("🖱 Click: " + step.getSelector());
                }

                case "extract" -> {
                    String text = page.textContent(step.getSelector());
                    context.put(testId, step.getExtractKey(), text);
                    System.out.println("💾 UI Extract: " + step.getExtractKey() + "=" + text);
                }

                default -> throw new RuntimeException("Unknown UI action: " + action);
            }
        }
    }
}