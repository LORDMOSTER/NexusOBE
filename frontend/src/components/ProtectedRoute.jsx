import React from 'react';

const ProtectedRoute = ({ children, allowedRoles, currentUser, onRedirect }) => {
  if (!currentUser) {
    onRedirect('login');
    return null;
  }
  
  if (!allowedRoles.includes(currentUser.role)) {
    // If not allowed, redirect to faculty portal as fallback
    onRedirect('faculty'); 
    return null;
  }
  
  return <>{children}</>;
};

export default ProtectedRoute;
