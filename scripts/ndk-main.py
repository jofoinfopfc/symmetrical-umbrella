"""Link with GNU ld's --wrap=main. Do not alter the pinned FFmpeg checkout."""
import sys
from pathlib import Path
Path(sys.argv[1]).write_text(r'''
#include <sys/prctl.h>
#include <signal.h>
#include <unistd.h>
extern int __real_main(int,char**);
int __wrap_main(int argc, char **argv) {
    pid_t owner=getppid();
    if(owner<=1 || prctl(PR_SET_PDEATHSIG,SIGKILL,0,0,0)<0 || getppid()!=owner) return 125;
    return __real_main(argc,argv);
}
''')
