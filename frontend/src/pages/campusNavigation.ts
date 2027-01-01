import {Landmark,BookOpen,Building2,Bus,CalendarDays,MessageSquare,GraduationCap,Users,Briefcase,FileCheck,Wallet,ShieldCheck,ClipboardList,Code2,Layers,BarChart3,Database} from 'lucide-react';
const defs=[
  {key:'admissions',title:'Admissions',icon:Landmark,roles:['ROLE_ADMISSIONS','ROLE_ADMIN','ROLE_MANAGEMENT']},
  {key:'library',title:'Library',icon:BookOpen,roles:['ROLE_LIBRARIAN','ROLE_STUDENT','ROLE_PARENT']},
  {key:'hostel',title:'Hostel',icon:Building2,roles:['ROLE_WARDEN','ROLE_STUDENT','ROLE_PARENT']},
  {key:'transport',title:'Transport',icon:Bus,roles:['ROLE_TRANSPORT','ROLE_STUDENT','ROLE_PARENT']},
  {key:'events',title:'Campus events',icon:CalendarDays,roles:['ROLE_STUDENT','ROLE_PARENT','ROLE_FACULTY','ROLE_COORDINATOR','ROLE_HOD','ROLE_PRINCIPAL','ROLE_ADMIN','ROLE_ALUMNI','ROLE_MANAGEMENT','ROLE_INSTRUCTOR']},
  {key:'grievances',title:'Grievances',icon:MessageSquare,roles:['ROLE_STUDENT','ROLE_PARENT','ROLE_ADMIN','ROLE_HOD','ROLE_PRINCIPAL']},
  {key:'coding-challenges',title:'Coding challenges',icon:Code2,roles:['ROLE_STUDENT','ROLE_FACULTY','ROLE_INSTRUCTOR','ROLE_PLACEMENT']},
  {key:'learning',title:'Learning & assessments',icon:GraduationCap,roles:['ROLE_STUDENT','ROLE_FACULTY','ROLE_INSTRUCTOR']},
  {key:'alumni',title:'Alumni & mentoring',icon:Users,roles:['ROLE_STUDENT','ROLE_ALUMNI','ROLE_ADMIN','ROLE_PRINCIPAL']},
  {key:'recruitment',title:'Recruiter network',icon:Briefcase,roles:['ROLE_RECRUITER','ROLE_STUDENT','ROLE_PLACEMENT','ROLE_ADMIN']},
  {key:'exam-office',title:'Exam schedules & seating',icon:ClipboardList,roles:['ROLE_STUDENT','ROLE_PARENT','ROLE_EXAMINATION','ROLE_ADMIN']},
  {key:'documents',title:'Digital documents',icon:FileCheck,roles:['ROLE_STUDENT','ROLE_PARENT','ROLE_ADMIN']},
  {key:'finance',title:'Finance ledger',icon:Wallet,roles:['ROLE_ADMIN','ROLE_PRINCIPAL','ROLE_MANAGEMENT']},
  {key:'leave',title:'Faculty leave',icon:CalendarDays,roles:['ROLE_FACULTY','ROLE_COORDINATOR','ROLE_HOD','ROLE_PRINCIPAL','ROLE_INSTRUCTOR']},
  {key:'master-data',title:'Master data & imports',icon:Database,roles:['ROLE_ADMIN']},
  {key:'project-progress',title:'Project progress & showcase',icon:Layers,roles:['ROLE_STUDENT','ROLE_FACULTY','ROLE_COORDINATOR','ROLE_HOD','ROLE_ADMIN','ROLE_PRINCIPAL','ROLE_MANAGEMENT']},
  {key:'accreditation',title:'Outcome-based education',icon:GraduationCap,roles:['ROLE_FACULTY','ROLE_HOD','ROLE_PRINCIPAL','ROLE_ADMIN','ROLE_MANAGEMENT']},
  {key:'insights',title:'Academic insights',icon:BarChart3,roles:['ROLE_STUDENT','ROLE_FACULTY','ROLE_COORDINATOR','ROLE_HOD','ROLE_PRINCIPAL','ROLE_MANAGEMENT']},
  {key:'payroll',title:'Payroll export ledger',icon:Wallet,roles:['ROLE_ADMIN','ROLE_PRINCIPAL']},
  {key:'system',title:'System administration',icon:ShieldCheck,roles:['ROLE_SYSTEM_ADMIN']},
];
export const campusDefinitions=defs;
export const campusRoles=Array.from(new Set(defs.flatMap(d=>d.roles)));
const homes:Record<string,string>={ROLE_ADMISSIONS:'admissions',ROLE_LIBRARIAN:'library',ROLE_WARDEN:'hostel',ROLE_TRANSPORT:'transport',ROLE_INSTRUCTOR:'learning',ROLE_ALUMNI:'alumni',ROLE_RECRUITER:'recruitment',ROLE_SYSTEM_ADMIN:'system'};
export const specialRoles=Object.keys(homes);
export const homeForRole=(role?:string)=>role==='ROLE_PARENT'?'/parent':role==='ROLE_STUDENT'?'/':role&&homes[role]?'/campus/'+homes[role]:'/staff';
export const campusNav=(role?:string)=>defs.filter(d=>d.roles.includes(role||'')).map(d=>({to:'/campus/'+d.key,label:d.title,icon:d.icon}));
export const specialRoleLabel=(role?:string)=>({ROLE_ADMISSIONS:'Admissions office',ROLE_LIBRARIAN:'Library management',ROLE_WARDEN:'Hostel management',ROLE_TRANSPORT:'Transport coordination',ROLE_INSTRUCTOR:'Instructor workspace',ROLE_ALUMNI:'Alumni network',ROLE_RECRUITER:'Recruiter workspace',ROLE_SYSTEM_ADMIN:'System administration'}[role||'']||'Campus services');
