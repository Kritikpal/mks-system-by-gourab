"use client";

import { Loader2, Send, Square } from "lucide-react";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { Textarea } from "@/components/ui/textarea";
import { ChatBlockCard } from "@/features/chat/chat-blocks";
import { chatApi, type ChatTurn } from "@/lib/api/endpoints";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

const MAX_HISTORY = 20;
const STARTERS = [
  "Which projects are behind plan?",
  "What is waiting for approval?",
  "Which vendors send their reports late?",
  "How far along is each project?",
  "Export the delayed tasks to Excel",
];

/** Read-only assistant for admins. Earlier turns are sent with each question; nothing is stored on the server. */
export function ChatSheet() {
  const [isOpen, setIsOpen] = useState(false);
  const [turns, setTurns] = useState<ChatTurn[]>([]);
  const [draft, setDraft] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [isPending, setIsPending] = useState(false);
  /** The lookup running now, and the reply as far as it has arrived. Neither is kept once the answer is whole. */
  const [status, setStatus] = useState<string | null>(null);
  const [partial, setPartial] = useState("");
  const end = useRef<HTMLDivElement>(null);
  const request = useRef<AbortController | null>(null);

  useEffect(() => {
    end.current?.scrollIntoView({ block: "end" });
  }, [turns, isPending, status, partial]);

  useEffect(() => () => request.current?.abort(), []);

  async function send(text: string) {
    const message = text.trim();
    if (!message || isPending) {
      return;
    }
    const history = turns.slice(-MAX_HISTORY);
    const controller = new AbortController();
    request.current = controller;
    let isAnswered = false;
    setError(null);
    setDraft("");
    setIsPending(true);
    setTurns((previous) => [...previous, { role: "user", text: message }]);
    try {
      await chatApi.stream(
        message,
        history,
        (event) => {
          if (event.type === "status") {
            // Words before a lookup are the model thinking aloud, not the answer.
            setPartial("");
            setStatus(event.text);
          } else if (event.type === "text") {
            setStatus(null);
            setPartial((previous) => previous + event.text);
          } else if (event.type === "done") {
            isAnswered = true;
            setTurns((previous) => [...previous, { role: "assistant", text: event.reply, blocks: event.blocks }]);
          } else {
            isAnswered = true;
            setError(event.message);
          }
        },
        controller.signal,
      );
      if (!isAnswered) {
        setError("The answer was cut off. Please try again.");
      }
    } catch (failure) {
      if (!controller.signal.aborted) {
        setError(errorMessage(failure));
      }
    } finally {
      setIsPending(false);
      setStatus(null);
      setPartial("");
    }
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void send(draft);
  }

  return (
    <Sheet open={isOpen} onOpenChange={setIsOpen}>
      <SheetTrigger render={<Button variant="outline" className={ui.topButton} />}>
        Ask assistant
      </SheetTrigger>
      <SheetContent>
        <SheetHeader>
          <SheetTitle>Ask about your projects</SheetTitle>
          <SheetDescription>
            Delays, pending approvals, progress, Excel exports. It can read your data but not change it.
          </SheetDescription>
        </SheetHeader>
        <div className={ui.chatLog}>
          {turns.length === 0 ? (
            <div className={ui.chatStarters}>
              {STARTERS.map((question) => (
                <button key={question} type="button" className={ui.chatStarter} onClick={() => void send(question)}>
                  {question}
                </button>
              ))}
            </div>
          ) : null}
          {turns.map((turn, index) =>
            turn.role === "user" ? (
              <p key={index} className={ui.chatUser}>
                {turn.text}
              </p>
            ) : (
              <div key={index} className={ui.chatAnswer}>
                <p className={ui.chatBot}>{turn.text}</p>
                {turn.blocks?.map((block, at) => (
                  <ChatBlockCard key={at} block={block} onNavigate={() => setIsOpen(false)} />
                ))}
              </div>
            ),
          )}
          {partial ? <p className={ui.chatBot}>{partial}</p> : null}
          {isPending && !partial ? (
            <p className={ui.chatStatus} role="status">
              <Loader2 className={ui.iconSpin} aria-hidden />
              {status ?? "Thinking"}
            </p>
          ) : null}
          {error ? <p className={ui.errorText}>{error}</p> : null}
          <div ref={end} />
        </div>
        <form onSubmit={handleSubmit} className={ui.chatForm}>
          <Textarea
            value={draft}
            onChange={(event) => setDraft(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter" && !event.shiftKey) {
                event.preventDefault();
                event.currentTarget.form?.requestSubmit();
              }
            }}
            maxLength={2000}
            placeholder="Which tasks are delayed in Hirakud?"
            aria-label="Your question"
          />
          {isPending ? (
            <Button type="button" size="icon" variant="outline" onClick={() => request.current?.abort()} aria-label="Stop">
              <Square className={ui.icon} />
            </Button>
          ) : (
            <Button type="submit" size="icon" disabled={!draft.trim()} aria-label="Send">
              <Send className={ui.icon} />
            </Button>
          )}
        </form>
      </SheetContent>
    </Sheet>
  );
}
