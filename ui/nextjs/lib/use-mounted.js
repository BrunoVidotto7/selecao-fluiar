import { useEffect, useRef } from 'react';

/** Ref that is true while the component is mounted: check it before acting on a late async result. */
export default function useMounted() {
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);
  return mounted;
}
