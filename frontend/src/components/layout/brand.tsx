import { Waves } from "lucide-react";
import { APP_NAME } from "@/config/env";
import { ui } from "@/styles/classes";

export function Brand({ prominent = false }: { prominent?: boolean }) {
  return (
    <div className={prominent ? "flex flex-col items-center gap-2.5 text-center" : ui.brand}>
      <span className={prominent ? `${ui.brandMark} size-12` : ui.brandMark}>
        <Waves className={prominent ? "size-7" : ui.icon} />
      </span>
      <span className={prominent ? "text-4xl font-bold tracking-wide text-primary sm:text-5xl" : ui.brandName}>
        {APP_NAME}
      </span>
    </div>
  );
}
