"use client";

import { Eye, EyeOff } from "lucide-react";
import { useState, type ComponentProps } from "react";
import { InputGroup, InputGroupAddon, InputGroupButton, InputGroupInput } from "@/components/ui/input-group";
import { ui } from "@/styles/classes";

/** A password field with a button that shows or hides what was typed. */
export function PasswordInput(props: Omit<ComponentProps<"input">, "type">) {
  const [visible, setVisible] = useState(false);
  const label = visible ? "Hide password" : "Show password";
  return (
    <InputGroup>
      <InputGroupInput {...props} type={visible ? "text" : "password"} />
      <InputGroupAddon align="inline-end">
        <InputGroupButton size="icon-xs" aria-label={label} title={label} onClick={() => setVisible((shown) => !shown)}>
          {visible ? <Eye className={ui.icon} /> : <EyeOff className={ui.icon} />}
        </InputGroupButton>
      </InputGroupAddon>
    </InputGroup>
  );
}
