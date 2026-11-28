export interface UserProfileRequest {
    firstName: string;
    lastName: string;
    email: string;
    phone: string;
  }
  
  export interface UserProfileResponse extends UserProfileRequest {
    id: string;
  }
  
  export interface AddressRequest {
    address: string;
    addressLine2?: string;
    postalCode: string;
    city: string;
    country: string;
  }
  
  export interface AddressResponse {
    id: string;
    address: string;
    addressLine2: string | null;
    postalCode: string;
    city: string;
    country: string;
  }