const path = require('path');
const { merge } = require('webpack-merge');
const common = require('./webpack.common.js');

process.env.NODE_ENV = process.env.NODE_ENV || 'development';

/**
 * Development build.
 *
 * Styles are injected by style-loader rather than extracted, so a CSS change is a hot
 * update instead of a rebuild. The dev server proxies the API to the two backend
 * services on the same paths NGINX uses in the deployed stack, so the frontend code
 * never needs to know which environment it is running in.
 */
module.exports = merge(common, {
  mode: 'development',
  // Full original sources in the debugger, at the cost of a slower first build.
  devtool: 'eval-source-map',

  output: {
    filename: 'static/js/[name].bundle.js',
    chunkFilename: 'static/js/[name].chunk.js',
  },

  devServer: {
    port: 3000,
    open: false,
    hot: true,
    // Any deep link must serve index.html; the router resolves it client-side.
    historyApiFallback: true,
    client: { overlay: { errors: true, warnings: false } },
    static: { directory: path.resolve(__dirname, 'public') },
    proxy: [
      {
        context: ['/api/v1/screening', '/api/v1/watchlist'],
        target: 'http://localhost:8082',
        changeOrigin: true,
      },
      {
        context: ['/api/v1', '/graphql', '/graphiql'],
        target: 'http://localhost:8081',
        changeOrigin: true,
      },
    ],
  },
});
