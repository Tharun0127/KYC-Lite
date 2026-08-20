const { merge } = require('webpack-merge');
const MiniCssExtractPlugin = require('mini-css-extract-plugin');
const CssMinimizerPlugin = require('css-minimizer-webpack-plugin');
const TerserPlugin = require('terser-webpack-plugin');
const { BundleAnalyzerPlugin } = require('webpack-bundle-analyzer');

process.env.NODE_ENV = 'production';
const common = require('./webpack.common.js');

/**
 * Production build.
 *
 * Every emitted asset carries a content hash, which is what lets NGINX serve
 * /static/** with a one-year immutable Cache-Control while index.html stays no-cache: a
 * deploy changes the hashes, the document points at the new names, and no client is ever
 * left holding a stale bundle.
 */
module.exports = merge(common, {
  mode: 'production',
  // Source maps are emitted but not referenced from the bundle, so stack traces can be
  // symbolicated in-house without shipping the sources to every visitor.
  devtool: 'hidden-source-map',
  bail: true,

  output: {
    filename: 'static/js/[name].[contenthash:8].js',
    chunkFilename: 'static/js/[name].[contenthash:8].chunk.js',
    assetModuleFilename: 'static/media/[name].[contenthash:8][ext]',
  },

  optimization: {
    minimize: true,
    minimizer: [
      new TerserPlugin({
        terserOptions: {
          compress: { drop_console: true, passes: 2 },
          format: { comments: false },
        },
        extractComments: false,
      }),
      new CssMinimizerPlugin(),
    ],
    // The runtime is separated so that a change to application code does not invalidate
    // the vendor chunk's hash.
    runtimeChunk: 'single',
    moduleIds: 'deterministic',
    splitChunks: {
      chunks: 'all',
      cacheGroups: {
        // React and Redux change on their own release cadence, not ours; keeping them in
        // their own chunk means a routine deploy leaves them cached.
        framework: {
          test: /[\/]node_modules[\/](react|react-dom|react-router|react-router-dom|@reduxjs|react-redux|redux)[\/]/,
          name: 'framework',
          priority: 40,
          enforce: true,
        },
        vendor: {
          test: /[\/]node_modules[\/]/,
          name: 'vendor',
          priority: 20,
        },
      },
    },
  },

  plugins: [
    new MiniCssExtractPlugin({
      filename: 'static/css/[name].[contenthash:8].css',
      chunkFilename: 'static/css/[name].[contenthash:8].chunk.css',
    }),
    // `npm run analyze` writes a treemap instead of opening a browser, so it works the
    // same way in CI as it does locally.
    ...(process.env.ANALYZE === 'true'
      ? [
          new BundleAnalyzerPlugin({
            analyzerMode: 'static',
            reportFilename: 'bundle-report.html',
            openAnalyzer: false,
          }),
        ]
      : []),
  ],
});
