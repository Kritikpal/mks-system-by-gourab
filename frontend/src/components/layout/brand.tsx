import { Waves } from "lucide-react";
import { APP_NAME } from "@/config/env";
import { ui } from "@/styles/classes";

export function Brand() {
  return (
    <div className={ui.brand}>
      <span className={ui.brandMark}>
        <Waves className={ui.icon} />
      </span>
      <span className={ui.brandName}>{APP_NAME}</span>
    </div>
  );
}
