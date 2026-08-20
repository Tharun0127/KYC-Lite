/**
 * Ambient declarations for stylesheet imports.
 *
 * A CSS Module resolves to a map of local class names; a plain stylesheet has no exports
 * and is imported only for its side effect. Without these, every `import styles from
 * './X.module.css'` is a type error even though webpack handles it fine.
 */
declare module '*.module.css' {
  const classes: Readonly<Record<string, string>>;
  export default classes;
}

declare module '*.css';

declare module '*.svg' {
  const url: string;
  export default url;
}
