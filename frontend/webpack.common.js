const path = require('path');
const HtmlWebpackPlugin = require('html-webpack-plugin');
const MiniCssExtractPlugin = require('mini-css-extract-plugin');

const isProduction = process.env.NODE_ENV === 'production';

/**
 * The whole style chain is declared here rather than half in dev and half in prod.
 * webpack-merge appends rules, so splitting it would produce two rules matching the same
 * files instead of one chain, and neither half would work on its own.
 *
 * Development injects styles through style-loader so a CSS change is a hot update;
 * production extracts them into a hashed stylesheet that can be cached for a year.
 */
const styleInjector = isProduction
  ? MiniCssExtractPlugin.loader
  : require.resolve('style-loader');

/**
 * Shared build configuration.
 *
 * Hand-written rather than generated, because the two things this project needs from a
 * bundler -- route-level code splitting and long-term asset caching -- are decisions a
 * scaffold hides. `webpack.dev.js` and `webpack.prod.js` merge onto this and differ only
 * where development and production genuinely need different behaviour.
 */
module.exports = {
  entry: {
    main: path.resolve(__dirname, 'src/index.tsx'),
  },

  output: {
    path: path.resolve(__dirname, 'dist'),
    // Absolute public path so the SPA fallback in NGINX can serve any deep link:
    // /applications/{id}/audit must still resolve /static/js/main.<hash>.js.
    publicPath: '/',
    clean: true,
  },

  resolve: {
    extensions: ['.tsx', '.ts', '.jsx', '.js'],
    alias: {
      '@app': path.resolve(__dirname, 'src/app'),
      '@features': path.resolve(__dirname, 'src/features'),
      '@components': path.resolve(__dirname, 'src/components'),
      '@styles': path.resolve(__dirname, 'src/styles'),
      '@domain': path.resolve(__dirname, 'src/types'),
      '@test': path.resolve(__dirname, 'src/test'),
    },
  },

  module: {
    rules: [
      {
        test: /\.[jt]sx?$/,
        exclude: /node_modules/,
        use: 'babel-loader',
      },
      {
        // Global stylesheets: tokens and resets, which must not be hashed into scope.
        test: /\.css$/,
        exclude: /\.module\.css$/,
        use: [
          styleInjector,
          { loader: require.resolve('css-loader'), options: { importLoaders: 1 } },
        ],
      },
      {
        // CSS Modules: every component stylesheet, scoped by generated class name.
        test: /\.module\.css$/,
        use: [
          styleInjector,
          {
            loader: require.resolve('css-loader'),
            options: {
              importLoaders: 1,
              modules: {
                // css-loader 7 defaults to named exports only; the components import the
                // whole map as a default, which is what keeps class references typed.
                namedExport: false,
                // Readable in development, short and stable in production.
                localIdentName: isProduction
                  ? '[hash:base64:8]'
                  : '[name]__[local]--[hash:base64:5]',
                exportLocalsConvention: 'camelCase',
              },
            },
          },
        ],
      },
      {
        test: /\.(png|jpe?g|gif|webp|avif)$/i,
        type: 'asset',
        parser: { dataUrlCondition: { maxSize: 8 * 1024 } },
        generator: { filename: 'static/media/[name].[contenthash:8][ext]' },
      },
      {
        test: /\.svg$/i,
        type: 'asset/resource',
        generator: { filename: 'static/media/[name].[contenthash:8][ext]' },
      },
      {
        test: /\.(woff2?|eot|ttf|otf)$/i,
        type: 'asset/resource',
        generator: { filename: 'static/fonts/[name].[contenthash:8][ext]' },
      },
    ],
  },

  plugins: [
    new HtmlWebpackPlugin({
      template: path.resolve(__dirname, 'public/index.html'),
      favicon: path.resolve(__dirname, 'public/favicon.svg'),
      // The document itself must never be cached; only the hashed bundles it references.
      meta: { 'Cache-Control': { 'http-equiv': 'Cache-Control', content: 'no-cache' } },
    }),
  ],

  performance: {
    // A 300 KB initial bundle is generous for this application; exceeding it means a
    // dependency has been pulled into the entry chunk that should have been split out.
    hints: 'warning',
    maxEntrypointSize: 300 * 1024,
    maxAssetSize: 300 * 1024,
  },
};
