import { AnimatedSapioField } from "@/components/visuals/animated-sapio-field";
import styles from "./auth.module.css";

export function AuthBrandPanel() {
  return (
    <aside aria-label="The Sapio philosophy" className={styles.visual}>
      <AnimatedSapioField />
      <div aria-hidden="true" className={styles.visualOverlay} />
      <p className={styles.label}>SAPIO</p>
      <div className={styles.editorial}>
        <h2>
          Understand before
          <br />
          you invest.
        </h2>
        <p>Research companies. Build your thesis. Invest with intention.</p>
      </div>
    </aside>
  );
}
