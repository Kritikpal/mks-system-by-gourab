import type { ReactNode } from "react";
import { ui } from "@/styles/classes";

type Props = {
  title: ReactNode;
  description?: string;
  actions?: ReactNode;
};

export function PageHeader({ title, description, actions }: Props) {
  return (
    <header className={ui.pageHeader}>
      <div>
        <h1 className={ui.pageTitle}>{title}</h1>
        {description ? <p className={ui.pageSubtitle}>{description}</p> : null}
      </div>
      {actions ? <div className={ui.rowWrap}>{actions}</div> : null}
    </header>
  );
}
