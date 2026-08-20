import type { ButtonHTMLAttributes } from 'react';
import styles from './Button.module.css';

type Variant = 'primary' | 'secondary' | 'danger' | 'ghost';

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
  /** Renders a busy state and blocks a second submission. */
  busy?: boolean;
}

/**
 * A real `<button>` with a variant.
 *
 * `type` defaults to "button" rather than the HTML default of "submit": inside the
 * wizard, an unmarked button that submits the form on Enter is a way to skip validation
 * by accident.
 */
export function Button({
  variant = 'secondary',
  busy = false,
  disabled,
  children,
  type = 'button',
  ...rest
}: ButtonProps) {
  return (
    <button
      {...rest}
      type={type}
      className={`${styles.button} ${styles[variant]} ${rest.className ?? ''}`}
      disabled={disabled || busy}
      aria-busy={busy || undefined}
    >
      {children}
    </button>
  );
}
