
import { useEffect, useRef, useState } from "react";
import { Bot, MessageCircle, Minus, Send, X, Trash2 } from "lucide-react";

import { askAiChat } from "../services/aiAssistantService";
import "./AiAssistantWidget.css";

interface ChatMessage {
  id: number;
  role: "user" | "assistant";
  text: string;
}

function AiAssistantWidget() {
  const [isOpen, setIsOpen] = useState(false);
  const [question, setQuestion] = useState("");
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState("");

  const messagesEndRef = useRef<HTMLDivElement>(null);
  const nextId = useRef(0);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({
      behavior: "smooth",
      block: "end",
    });
  }, [messages, isLoading, isOpen]);

  async function handleSend(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();

    const text = question.trim();
    if (!text || isLoading) return;

    setQuestion("");
    setError("");

    setMessages((previous) => [
      ...previous,
      { id: ++nextId.current, role: "user", text },
    ]);

    setIsLoading(true);

    try {
      const result = await askAiChat(text);

      setMessages((previous) => [
        ...previous,
        {
          id: ++nextId.current,
          role: "assistant",
          text: result.answer,
        },
      ]);
    } catch {
      setError(
        "Impossible d'obtenir une réponse. Vérifiez que Spring Boot, FastAPI et Ollama fonctionnent."
      );
    } finally {
      setIsLoading(false);
    }
  }

  function clearConversation() {
    if (isLoading) return;
    setMessages([]);
    setQuestion("");
    setError("");
  }

  return (
    <div className="ai-assistant">
      {isOpen ? (
        <section
          className="ai-assistant-window"
          aria-label="Assistant IA SmartMaint"
        >
          <header className="ai-assistant-header">
            <div className="ai-assistant-title">
              <Bot size={22} />
              <div>
                <strong>SmartMaint IA</strong>
                <small>Assistant intelligent</small>
              </div>
            </div>

            <div className="ai-assistant-actions">
              <button
                type="button"
                aria-label="Nouvelle conversation"
                title="Effacer la conversation"
                onClick={clearConversation}
                disabled={isLoading}
              >
                <Trash2 size={17} />
              </button>

              <button
                type="button"
                aria-label="Réduire l'assistant"
                title="Réduire"
                onClick={() => setIsOpen(false)}
              >
                <Minus size={18} />
              </button>

              <button
                type="button"
                aria-label="Fermer l'assistant"
                title="Fermer"
                onClick={() => setIsOpen(false)}
              >
                <X size={18} />
              </button>
            </div>
          </header>

          <div className="ai-assistant-messages" aria-live="polite">
            {messages.length === 0 && (
              <div className="ai-assistant-welcome">
                <Bot size={28} />
                <strong>Bonjour !</strong>
                <p>
                  Je suis votre assistant SmartMaint.
                  Posez-moi votre question.
                </p>
              </div>
            )}

            {messages.map((message) => (
              <div
                key={message.id}
                className={`ai-assistant-message ${
                  message.role === "user"
                    ? "ai-assistant-message-user"
                    : "ai-assistant-message-bot"
                }`}
              >
                <strong>
                  {message.role === "user"
                    ? "Vous"
                    : "SmartMaint IA"}
                </strong>
                <p>{message.text}</p>
              </div>
            ))}

            {isLoading && (
              <p className="ai-assistant-loading" role="status">
                SmartMaint IA prépare sa réponse...
              </p>
            )}

            {error && (
              <p className="ai-assistant-error" role="alert">
                {error}
              </p>
            )}

            <div ref={messagesEndRef} />
          </div>

          <form
            className="ai-assistant-form"
            onSubmit={(event) => void handleSend(event)}
          >
            <input
              type="text"
              value={question}
              onChange={(event) => setQuestion(event.target.value)}
              placeholder="Écrivez votre message..."
              aria-label="Message pour SmartMaint IA"
              disabled={isLoading}
              maxLength={2000}
            />

            <button
              type="submit"
              aria-label="Envoyer le message"
              title="Envoyer"
              disabled={!question.trim() || isLoading}
            >
              <Send size={18} />
            </button>
          </form>
        </section>
      ) : (
        <button
          type="button"
          className="ai-assistant-trigger"
          aria-label="Ouvrir l'assistant IA"
          title="SmartMaint IA"
          onClick={() => setIsOpen(true)}
        >
          <MessageCircle size={30} />
        </button>
      )}
    </div>
  );
}

export default AiAssistantWidget;
