// CloudFront Function (viewer request) for the static site:
//   /           -> /index.html
//   /foo/       -> /foo/index.html
//   /foo        -> /foo/index.html  (no file extension)
// Requests for real files (with an extension) pass through untouched.
function handler(event) {
  var request = event.request;
  var uri = request.uri;

  if (uri.endsWith('/')) {
    request.uri = uri + 'index.html';
  } else if (!uri.split('/').pop().includes('.')) {
    request.uri = uri + '/index.html';
  }
  return request;
}
