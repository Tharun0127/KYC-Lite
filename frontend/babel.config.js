/**
 * One Babel configuration for both toolchains.
 *
 * Webpack and Jest transform the same source, so they share this file rather than
 * running a bundler transform in the build and a separate ts-jest pipeline in tests --
 * which is how a test suite ends up passing against code the bundler compiles
 * differently.
 */
module.exports = {
  presets: [
    [
      '@babel/preset-env',
      {
        // Webpack reads browserslist from package.json; Jest needs the current Node.
        targets: process.env.NODE_ENV === 'test' ? { node: 'current' } : undefined,
        bugfixes: true,
      },
    ],
    ['@babel/preset-react', { runtime: 'automatic' }],
    '@babel/preset-typescript',
  ],
};
