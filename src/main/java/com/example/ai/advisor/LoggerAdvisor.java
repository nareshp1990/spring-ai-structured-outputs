package com.example.ai.advisor;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.core.Ordered;

/**
 * A custom logging advisor that intercepts every non-streaming ChatClient call.
 *
 * <p>How Spring AI advisors work (around-advice pattern):
 * <ol>
 *   <li><b>Pre-call</b>  – inspect / modify the outgoing {@link ChatClientRequest}.</li>
 *   <li><b>Delegate</b>  – call {@code chain.nextCall(request)} to invoke the next advisor
 *       in the chain, eventually reaching the actual LLM.</li>
 *   <li><b>Post-call</b> – inspect / modify the incoming {@link ChatClientResponse}.</li>
 * </ol>
 *
 * <p>Key API in Spring AI 2.0.0-M2:
 * <ul>
 *   <li>Interface: {@link CallAdvisor} (replaces the older {@code CallAroundAdvisor}).</li>
 *   <li>Chain method: {@link CallAdvisorChain#nextCall(ChatClientRequest)}.</li>
 *   <li>{@code getOrder()} controls the position in the advisor chain; lower = earlier.</li>
 * </ul>
 *
 * <p>This advisor logs:
 * <ul>
 *   <li>All prompt messages sent to the model.</li>
 *   <li>Raw response content returned by the model.</li>
 *   <li>Elapsed time for the LLM round-trip.</li>
 *   <li>Token-usage metadata (prompt / completion / total).</li>
 * </ul>
 */
@Slf4j
public class LoggerAdvisor implements CallAdvisor {

    private final int order;

    public LoggerAdvisor() {
        this(Ordered.LOWEST_PRECEDENCE);
    }

    public LoggerAdvisor(int order) {
        this.order = order;
    }

    @Override
    public String getName() {
        return this.getClass().getSimpleName();
    }

    @Override
    public int getOrder() {
        return order;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest chatClientRequest,
                                         CallAdvisorChain chain) {

        // ── PRE-CALL: log outgoing prompt ──────────────────────────────────
        log.debug("╔══════════════════════ LLM REQUEST ══════════════════════╗");
        chatClientRequest.prompt().getInstructions().forEach(msg ->
                log.debug("  [{}] {}", msg.getMessageType(), msg.getText())
        );
        log.debug("╚═════════════════════════════════════════════════════════╝");

        long startMs = System.currentTimeMillis();

        // ── DELEGATE to the next advisor / actual LLM call ─────────────────
        ChatClientResponse chatClientResponse = chain.nextCall(chatClientRequest);

        long durationMs = System.currentTimeMillis() - startMs;

        // ── POST-CALL: log incoming response ───────────────────────────────
        log.debug("╔══════════════════════ LLM RESPONSE ═════════════════════╗");
        log.debug("  Duration : {}ms", durationMs);

        var result = chatClientResponse.chatResponse().getResult();
        if (result != null && result.getOutput() != null) {
            log.debug("  Content  : {}", result.getOutput().getText());
        }

        var usage = chatClientResponse.chatResponse().getMetadata().getUsage();
        if (usage != null) {
            log.debug("  Tokens   : prompt={}, completion={}, total={}",
                    usage.getPromptTokens(),
                    usage.getCompletionTokens(),
                    usage.getTotalTokens());
        }
        log.debug("╚═════════════════════════════════════════════════════════╝");

        return chatClientResponse;
    }
}
