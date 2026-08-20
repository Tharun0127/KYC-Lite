/**
 * Jest reuses the Babel pipeline from babel.config.js, so tests run against the same
 * transform as the bundle.
 */
module.exports = {
  testEnvironment: 'jsdom',
  testEnvironmentOptions: {
    // MSW 2 resolves its Node interceptors through the "node" export condition; jsdom
    // otherwise picks the browser build and the request handlers never fire.
    customExportConditions: [''],
  },
  setupFiles: ['<rootDir>/src/test/polyfills.ts'],
  setupFilesAfterEnv: ['<rootDir>/src/test/setup.ts'],
  roots: ['<rootDir>/src'],
  testMatch: ['**/*.test.{ts,tsx}'],
  moduleNameMapper: {
    // CSS Modules return their key as the class name, so tests can assert on styling
    // hooks without depending on a generated hash.
    '\.module\.css$': 'identity-obj-proxy',
    '\.css$': '<rootDir>/src/test/styleMock.ts',
    '^@app/(.*)$': '<rootDir>/src/app/$1',
    '^@features/(.*)$': '<rootDir>/src/features/$1',
    '^@components/(.*)$': '<rootDir>/src/components/$1',
    '^@styles/(.*)$': '<rootDir>/src/styles/$1',
    '^@domain/(.*)$': '<rootDir>/src/types/$1',
    '^@test/(.*)$': '<rootDir>/src/test/$1',
  },
  collectCoverageFrom: [
    'src/**/*.{ts,tsx}',
    '!src/**/*.d.ts',
    '!src/index.tsx',
    '!src/test/**',
    '!src/**/*.test.{ts,tsx}',
  ],
  coverageThreshold: {
    global: {
      lines: 70,
      statements: 70,
      branches: 60,
      functions: 65,
    },
  },
  coverageReporters: ['text-summary', 'lcov'],
  clearMocks: true,
  restoreMocks: true,
};
