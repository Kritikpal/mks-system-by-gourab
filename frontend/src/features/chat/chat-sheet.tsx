"use client";

import { useMutation } from "@tanstack/react-query";
import { Loader2, Send } from "lucide-react";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { Textarea } from "@/components/ui/textarea";
import { chatApi, type ChatTurn } from "@/lib/api/endpoints";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

const MAX_HISTORY = 20;

/** Read-only assistant for admins. Earlier turns are sent with each question; nothing is stored on the server. */
export function ChatSheet() {
  const [turns, setTurns] = useState<ChatTurn[]>([]);
  const [draft, setDraft] = useState("");
  const [error, setError] = useState<string | null>(null);
  const end = useRef<HTMLDivElement>(null);

  const ask = useMutation({
    mutationFn: (message: string) => chatApi.ask(message, turns.slice(-MAX_HISTORY)),
    onSuccess: (answer) => setTurns((previous) => [...previous, { role: "assistant", text: answer.reply }]),
    onError: (failure) => setError(errorMessage(failure)),
  });

  useEffect(() => {
    end.current?.scrollIntoView({ block: "end" });
  }, [turns, ask.isPending]);

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const message = draft.trim();
    if (!message || ask.isPending) {
      return;
    }
    setError(null);
    setDraft("");
    ask.mutate(message);
    setTurns((previous) => [...previous, { role: "user", text: message }]);
  }

  return (
    <Sheet>
      <SheetTrigger render={<Button variant="outline" className={ui.topButton} />}>
        Ask assistant
      </SheetTrigger>
      <SheetContent>
        <SheetHeader>
          <SheetTitle>Ask about your projects</SheetTitle>
          <SheetDescription>Delays, pending approvals, progress. It can read your data but not change it.</SheetDescription>
        </SheetHeader>
        <div className={ui.chatLog}>
          {turns.map((turn, index) => (
            <p key={index} className={turn.role === "user" ? ui.chatUser : ui.chatBot}>
              {turn.text}
            </p>
          ))}
          {ask.isPending ? <Loader2 className={ui.iconSpin} aria-label="Thinking" /> : null}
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
          <Button type="submit" size="icon" disabled={ask.isPending || !draft.trim()} aria-label="Send">
            <Send className={ui.icon} />
          </Button>
        </form>
      </SheetContent>
    </Sheet>
  );
}
